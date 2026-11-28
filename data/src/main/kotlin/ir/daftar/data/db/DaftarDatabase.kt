package ir.daftar.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        CounterpartyEntity::class,
        TransactionEntity::class,
        TransactionSplitEntity::class,
        BillEntity::class,
        RecurringRuleEntity::class,
        RecurringOccurrenceEntity::class,
        ObligationEntity::class,
        CreditEntity::class,
        ReminderEntity::class,
        PackageEntity::class,
        SmsRawEntity::class,
        ParseResultEntity::class,
        SourceEntity::class,
        TemplateRuleEntity::class,
        LearnedRuleEntity::class,
        AuditLogEntity::class,
        EntryTemplateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class DaftarDatabase : RoomDatabase() {

    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun counterpartyDao(): CounterpartyDao
    abstract fun transactionDao(): TransactionDao
    abstract fun splitDao(): SplitDao
    abstract fun billDao(): BillDao
    abstract fun planDao(): PlanDao
    abstract fun smsDao(): SmsDao
    abstract fun auditDao(): AuditDao

    companion object {
        private const val DB_NAME = "daftar.db"

        @Volatile
        private var instance: DaftarDatabase? = null

        /** True when the database is encrypted with SQLCipher. */
        @Volatile
        var encrypted: Boolean = false
            private set

        /**
         * SQLCipher registers its native methods from JNI_OnLoad, so
         * libsqlcipher.so must be loaded before the first database access.
         * The library does not self-load and SupportOpenHelperFactory does not
         * load it either; without this every open throws UnsatisfiedLinkError
         * on nativeOpen. Guarded so a partially available native lib degrades
         * to a clear failure instead of an opaque one.
         */
        private fun loadNativeLibrary() {
            try {
                System.loadLibrary("sqlcipher")
            } catch (e: UnsatisfiedLinkError) {
                throw IllegalStateException(
                    "libsqlcipher.so could not be loaded; encrypted storage is unavailable",
                    e,
                )
            }
        }

        fun get(context: Context): DaftarDatabase {
            return instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }
        }

        private fun build(context: Context): DaftarDatabase {
            loadNativeLibrary()
            val passphrase = runCatching { DbPassphrase.getOrCreate(context) }.getOrNull()
            val builder = Room.databaseBuilder(context, DaftarDatabase::class.java, DB_NAME)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON")
                    }
                })

            if (passphrase != null) {
                // SQLCipher: the file is unreadable without the keystore-wrapped key.
                builder.openHelperFactory(
                    SupportOpenHelperFactory(passphrase) as SupportSQLiteOpenHelper.Factory
                )
                encrypted = true
            } else {
                encrypted = false
            }
            return builder.build()
        }

        @Synchronized
        fun close() {
            instance?.close()
            instance = null
        }
    }
}
