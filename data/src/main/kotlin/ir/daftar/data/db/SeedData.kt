package ir.daftar.data.db

import ir.daftar.core.model.Category
import ir.daftar.core.model.CategoryKind

/** Persian starter categories; users can rename, recolor and archive them. */
object SeedData {

    const val CAT_FOOD = "cat-food"
    const val CAT_GROCERY = "cat-grocery"
    const val CAT_TRANSPORT = "cat-transport"
    const val CAT_HOME = "cat-home"
    const val CAT_BILLS = "cat-bills"
    const val CAT_HEALTH = "cat-health"
    const val CAT_CLOTHES = "cat-clothes"
    const val CAT_EDUCATION = "cat-education"
    const val CAT_FUN = "cat-fun"
    const val CAT_GIFTS = "cat-gifts"
    const val CAT_DEBT = "cat-debt"
    const val CAT_FEE = "cat-fee"
    const val CAT_INCOME_SALARY = "cat-salary"
    const val CAT_INCOME_RENT = "cat-rent-in"
    const val CAT_INCOME_OTHER = "cat-income-other"
    const val CAT_TRANSFER = "cat-transfer"

    val categories: List<Category> = listOf(
        Category(CAT_FOOD, "خوراک و رستوران", CategoryKind.EXPENSE, iconKey = "restaurant", colorArgb = 0xFFE07A5F, sortOrder = 1),
        Category(CAT_GROCERY, "خرید روزانه", CategoryKind.EXPENSE, iconKey = "cart", colorArgb = 0xFF81B29A, sortOrder = 2),
        Category(CAT_TRANSPORT, "حمل‌ونقل", CategoryKind.EXPENSE, iconKey = "car", colorArgb = 0xFF3D85C6, sortOrder = 3),
        Category(CAT_HOME, "خانه", CategoryKind.EXPENSE, iconKey = "home", colorArgb = 0xFF8E7DBE, sortOrder = 4),
        Category(CAT_BILLS, "قبوض", CategoryKind.EXPENSE, iconKey = "receipt", colorArgb = 0xFFF2CC8F, sortOrder = 5),
        Category(CAT_HEALTH, "سلامت", CategoryKind.EXPENSE, iconKey = "heart", colorArgb = 0xFFD46A6A, sortOrder = 6),
        Category(CAT_CLOTHES, "پوشاک", CategoryKind.EXPENSE, iconKey = "shirt", colorArgb = 0xFFB56576, sortOrder = 7),
        Category(CAT_EDUCATION, "آموزش", CategoryKind.EXPENSE, iconKey = "book", colorArgb = 0xFF577590, sortOrder = 8),
        Category(CAT_FUN, "تفریح", CategoryKind.EXPENSE, iconKey = "star", colorArgb = 0xFFF4A261, sortOrder = 9),
        Category(CAT_GIFTS, "هدیه و کمک", CategoryKind.EXPENSE, iconKey = "gift", colorArgb = 0xFFE76F51, sortOrder = 10),
        Category(CAT_DEBT, "بدهی و اقساط", CategoryKind.EXPENSE, iconKey = "handshake", colorArgb = 0xFF6D6875, sortOrder = 11),
        Category(CAT_FEE, "کارمزد", CategoryKind.EXPENSE, iconKey = "percent", colorArgb = 0xFF9A8C98, sortOrder = 12),
        Category(CAT_INCOME_SALARY, "حقوق", CategoryKind.INCOME, iconKey = "wallet", colorArgb = 0xFF2A9D8F, sortOrder = 20),
        Category(CAT_INCOME_RENT, "کرایه دریافتی", CategoryKind.INCOME, iconKey = "key", colorArgb = 0xFF457B9D, sortOrder = 21),
        Category(CAT_INCOME_OTHER, "درآمد دیگر", CategoryKind.INCOME, iconKey = "plus", colorArgb = 0xFF588157, sortOrder = 22),
        Category(CAT_TRANSFER, "انتقال بین حساب‌ها", CategoryKind.TRANSFER, iconKey = "swap", colorArgb = 0xFF8D99AE, sortOrder = 30),
    )

    /** Category used for a matched bill payment. */
    const val CAT_BILLS_ID = CAT_BILLS

    fun categoryById(id: String?): Category? = categories.firstOrNull { it.id == id }
}
