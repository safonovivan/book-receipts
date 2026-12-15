package ru.bookreceipts.app.data

data class ShoppingItem(
    val id: Long = 0L,
    val uid: String = "",
    val name: String,
    val qty: Double? = null,
    val unit: String? = null,
    val group: String = ShoppingGroup.OTHER.title,
    val checked: Boolean = false,
    val source: String? = null,
    val note: String? = null,
    val sort: Int = 0,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null
)

enum class ShoppingGroup(val title: String) {
    VEGETABLES("Овощи и фрукты"),
    MEAT("Мясо и рыба"),
    DAIRY("Молочное"),
    GROCERY("Бакалея"),
    OTHER("Прочее");

    companion object {
        val ordered: List<ShoppingGroup> = listOf(VEGETABLES, MEAT, DAIRY, GROCERY, OTHER)
    }
}

private val vegetables = listOf(
    "помидор", "томат", "черри", "огурец", "перец", "лук", "чеснок", "морков", "картоф",
    "картош", "тыкв", "кабач", "баклаж", "капуст", "свекл", "редис", "редиск", "зелень",
    "петрушк", "укроп", "базилик", "кинз", "салат", "шпинат", "авокадо", "яблок", "груш",
    "банан", "лимон", "лайм", "апельсин", "мандарин", "ягод", "клубник", "малин", "вишн",
    "черешн", "виноград", "слив", "персик", "абрикос", "гриб", "шампиньон"
)

private val meat = listOf(
    "мясо", "куриц", "курин", "куриные", "бедро", "грудк", "филе", "свинин", "говядин",
    "баранин", "фарш", "колбас", "сосиск", "бекон", "ветчин", "рыб", "лосос", "треск",
    "тунец", "сельд", "скумбри", "креветк", "кальмар", "мидии", "яйц"
)

private val dairy = listOf(
    "молок", "сливк", "кефир", "ряженк", "йогурт", "сметан", "творог", "сыр", "пармезан",
    "масло сливочное", "сливочное масло", "брынз", "моцарелл", "фета"
)

private val grocery = listOf(
    "мука", "сахар", "соль", "сода", "разрыхлит", "дрожж", "крупа", "рис", "гречк",
    "макарон", "спагетти", "паст", "вермишел", "овсян", "хлопья", "крахмал", "масло",
    "уксус", "соус", "кетчуп", "майонез", "горчиц", "специ", "перец черн", "корица",
    "ванил", "мед", "орех", "изюм", "курага", "шоколад", "какао", "кофе", "чай", "вода",
    "бульон", "фасол", "горош", "чечевиц", "кукуруз"
)

fun groupFor(name: String): ShoppingGroup {
    val text = name.lowercase().trim()
    return when {
        dairy.any { text.contains(it) } -> ShoppingGroup.DAIRY
        meat.any { text.contains(it) } -> ShoppingGroup.MEAT
        grocery.any { text.contains(it) } -> ShoppingGroup.GROCERY
        vegetables.any { text.contains(it) } -> ShoppingGroup.VEGETABLES
        else -> ShoppingGroup.OTHER
    }
}

data class ShoppingMatchKey(
    val name: String,
    val unit: String,
    val group: String,
    val source: String?
)

fun shoppingMatchKey(item: ShoppingItem): ShoppingMatchKey {
    val name = item.name.trim().lowercase()
    val unit = item.unit?.trim()?.lowercase().orEmpty()
    val source = if (item.qty == null) {
        item.source?.trim()?.lowercase()?.ifBlank { null }
    } else {
        null
    }
    return ShoppingMatchKey(name, unit, item.group, source)
}
