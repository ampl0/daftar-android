package ir.daftar.parser

import ir.daftar.core.model.Extraction
import java.time.Instant
import java.time.ZoneId

/**
 * On-device unsupervised template induction (the "DNA compiler").
 *
 * Idea: messages that share a [SmsDna] fingerprint belong to the same family. Once a
 * family has been seen [minSamples] times we know its *stable skeleton*, so we can
 * compile a deterministic extractor for it without any labelled data — and use it on
 * the very next message of that family, even one from a bank we have never seen.
 *
 * Each [Cluster] keeps:
 *  - a representative DNA and the examples seen,
 *  - the label words that reliably precede the amount / balance / account,
 *  - a sample count (confidence grows with it).
 *
 * This class is pure and deterministic: no model file, no network, testable on the JVM.
 */
class DnaClusterer(
    private val similarityThreshold: Double = 0.82,
    private val minSamples: Int = 3,
    private val maxClusters: Int = 512,
    private val zone: ZoneId = ZoneId.of("Asia/Tehran"),
) {

    inner class Cluster(
        val id: Long,
        var representativeDna: String,
        var count: Int = 0,
        val senders: MutableSet<String> = mutableSetOf(),
        /** Label words that preceded each field across the samples. */
        val amountLabels: MutableMap<String, Int> = mutableMapOf(),
        val balanceLabels: MutableMap<String, Int> = mutableMapOf(),
        val accountLabels: MutableMap<String, Int> = mutableMapOf(),
        var amountSeen: Int = 0,
        var signSeen: Int = 0,
    ) {
        /** A stable majority label, or null if there is no clear winner. */
        fun dominant(map: Map<String, Int>): String? {
            if (map.isEmpty()) return null
            val (label, n) = map.entries.maxByOrNull { it.value } ?: return null
            return if (n * 2 >= count && label.isNotBlank()) label else null
        }

        val mature: Boolean get() = count >= minSamples
    }

    private val clusters = LinkedHashMap<Long, Cluster>()
    private var nextId = 1L

    fun clusters(): List<Cluster> = clusters.values.toList()

    /**
     * Feeds one normalized message and returns the cluster it belonged to (existing
     * or freshly created). Also records the labels before the amount/balance/account,
     * which is what makes later extraction deterministic.
     */
    fun observe(normalized: String, sender: String?, extraction: Extraction?): Cluster {
        val dna = SmsDna.extract(normalized)
        val cluster = findCluster(dna) ?: newCluster(dna)
        cluster.count++
        if (sender != null) cluster.senders += sender

        extraction?.let { e ->
            val amount = e.amountRial
            if (amount != null && amount > 0) {
                cluster.amountSeen++
                labelOf(normalized, amount, strict = true)?.let { bump(cluster.amountLabels, it) }
            }
            val balance = e.balanceAfterRial
            if (balance != null) {
                labelOf(normalized, balance, strict = true)?.let { bump(cluster.balanceLabels, it) }
            }
            val account = e.accountHint
            if (account != null) {
                account.toLongOrNull()?.let { acct ->
                    labelOf(normalized, acct, strict = false)?.let { bump(cluster.accountLabels, it) }
                }
            }
        }
        // Keep a representative: the shortest DNA is the least noisy.
        if (dna.length < cluster.representativeDna.length) cluster.representativeDna = dna
        return cluster
    }

    /**
     * Tries to extract using the compiled skeleton of a mature cluster. Returns null
     * when the message belongs to no mature cluster or the skeleton cannot find the
     * amount — the caller then falls back to the normal review flow.
     */
    fun extract(normalized: String, receivedAt: Instant): Extraction? {
        val dna = SmsDna.extract(normalized)
        val cluster = findCluster(dna) ?: return null
        if (!cluster.mature) return null
        val amountLabel = cluster.dominant(cluster.amountLabels) ?: return null
        val balanceLabel = cluster.dominant(cluster.balanceLabels)

        val amount = valueAfterLabel(normalized, amountLabel) ?: return null
        if (amount <= 0) return null
        val balance = balanceLabel?.let { valueAfterLabel(normalized, it) }

        // Sign detection: the char right after the amount token ('-' expense, '+' income).
        val amountToken = Amounts.findAll(normalized).firstOrNull { it.valueRial == amount }
        val after = amountToken?.let { normalized.drop(it.end + 1).trimStart() } ?: ""
        val direction = when {
            after.startsWith("-") -> ir.daftar.core.model.TxDirection.EXPENSE
            after.startsWith("+") -> ir.daftar.core.model.TxDirection.INCOME
            else -> ir.daftar.core.model.TxDirection.EXPENSE
        }

        val occurred = SmsDateInference.parse(normalized, receivedAt, zone)?.instant ?: receivedAt
        // Confidence grows with the number of samples but never pretends to be certain.
        val confidence = (0.55 + 0.05 * cluster.count).coerceAtMost(0.9)

        return Extraction(
            messageType = ir.daftar.core.model.MessageType.BANK_TX,
            confidence = confidence,
            source = ir.daftar.core.model.ExtractionSource.RULE_TEMPLATE,
            amountRial = amount,
            direction = direction,
            balanceAfterRial = balance,
            occurredAt = occurred,
            needsReview = confidence < 0.8,
            reviewReasons = listOf("dna_cluster"),
            templateId = "dna-${cluster.id}",
        )
    }

    // ------------------------------------------------------------------ internals

    private fun findCluster(dna: String): Cluster? {
        var best: Cluster? = null
        var bestScore = 0.0
        for (c in clusters.values) {
            val score = SmsDna.similarity(dna, c.representativeDna)
            if (score >= similarityThreshold && score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best
    }

    private fun newCluster(dna: String): Cluster {
        if (clusters.size >= maxClusters) {
            // Forget the least-seen cluster to stay bounded on a phone.
            val victim = clusters.values.minByOrNull { it.count }
            if (victim != null) clusters.remove(victim.id)
        }
        val cluster = Cluster(id = nextId++, representativeDna = dna)
        clusters[cluster.id] = cluster
        return cluster
    }

    /** The label word that precedes a value in the text (e.g. "مبلغ" in "مبلغ 1,538,460"). */
    private fun labelOf(normalized: String, value: Long, strict: Boolean): String? {
        val variants = setOf(value.toString(), formatGrouped(value))
        for (v in variants) {
            val idx = normalized.indexOf(v)
            if (idx <= 0) continue
            val before = normalized.substring((idx - 24).coerceAtLeast(0), idx)
            val word = before.trimEnd(':', ' ', '-', '/', '،', ',').split(' ', '/').lastOrNull() ?: continue
            val clean = word.filter { it.isLetter() || it == '\u200C' }
            if (clean.length in 2..16) return clean
        }
        if (strict) return null
        return null
    }

    private fun valueAfterLabel(normalized: String, label: String): Long? {
        val idx = normalized.indexOf(label)
        if (idx < 0) return null
        val tail = normalized.substring(idx + label.length).take(40)
        return Amounts.findAll(tail).firstOrNull()?.valueRial
    }

    private fun formatGrouped(value: Long): String = value.toString().reversed().chunked(3).joinToString(",").reversed()

    private fun bump(map: MutableMap<String, Int>, key: String) {
        map[key] = (map[key] ?: 0) + 1
    }

    // ------------------------------------------------------------------ persistence

    /**
     * Serializes clusters to a compact, line-based text form (no JSON library needed
     * on the JVM side). Each line: id|count|dna|senders|amountLabels|balanceLabels.
     * Labels are `word=freq` joined by `;`.
     */
    fun serialize(): String = clusters.values.joinToString("\n") { c ->
        listOf(
            c.id.toString(),
            c.count.toString(),
            c.representativeDna,
            c.senders.joinToString(";"),
            c.amountLabels.entries.joinToString(";") { "${it.key}=${it.value}" },
            c.balanceLabels.entries.joinToString(";") { "${it.key}=${it.value}" },
        ).joinToString("|")
    }

    fun loadFrom(text: String?) {
        if (text.isNullOrBlank()) return
        for (line in text.split('\n')) {
            val parts = line.split('|')
            if (parts.size < 3) continue
            val id = parts[0].toLongOrNull() ?: continue
            val count = parts[1].toIntOrNull() ?: continue
            val dna = parts[2]
            if (dna.isBlank()) continue
            val cluster = Cluster(id = id, representativeDna = dna, count = count)
            if (parts.size > 3 && parts[3].isNotBlank()) parts[3].split(';').forEach { cluster.senders += it }
            if (parts.size > 4) cluster.amountLabels.putAll(parseMap(parts[4]))
            if (parts.size > 5) cluster.balanceLabels.putAll(parseMap(parts[5]))
            clusters[id] = cluster
            if (id >= nextId) nextId = id + 1
        }
    }

    private fun parseMap(s: String): Map<String, Int> =
        s.split(';').mapNotNull { entry ->
            val i = entry.lastIndexOf('=')
            if (i <= 0) return@mapNotNull null
            val k = entry.substring(0, i)
            val v = entry.substring(i + 1).toIntOrNull() ?: return@mapNotNull null
            if (k.isBlank()) null else k to v
        }.toMap()
}
