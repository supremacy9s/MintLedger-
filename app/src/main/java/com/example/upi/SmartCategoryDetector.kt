package com.example.upi

import com.example.model.ExpenseCategory
import java.util.Locale

object SmartCategoryDetector {

    private val categoryKeywords: List<Pair<ExpenseCategory, List<String>>> = listOf(
        ExpenseCategory.GROCERIES to listOf(
            "zepto", "blinkit", "instamart", "bigbasket", "dmart", "d-mart", "reliance smart",
            "more supermarket", "kirana", "grocery", "groceries", "vegetable", "fruits",
            "dairy", "milk", "amul", "mother dairy", "supermarket", "fresh", "meat", "licious"
        ),
        ExpenseCategory.FOOD to listOf(
            "swiggy", "zomato", "dominos", "domino's", "pizza", "McDonald", "kfc", "burger",
            "starbucks", "blue tokai", "third wave", "chai", "tea", "coffee", "cafe",
            "restaurant", "dhaba", "bakery", "sweets", "biryani", "tiffin", "canteen",
            "haldiram", "bikanervala", "eatfit", "eatsure", "faasos", "behrouz"
        ),
        ExpenseCategory.TRANSPORT to listOf(
            "uber", "ola", "rapido", "namma yatri", "metro", "irctc", "rail", "redbus",
            "petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum",
            "shell", "fastag", "toll", "parking", "auto", "cab", "taxi", "airline", "indigo", "air india"
        ),
        ExpenseCategory.BILLS to listOf(
            "airtel", "jio", "vi ", "vodafone", "bsnl", "act fibernet", "hathway", "tataplay",
            "tata play", "dth", "electricity", "bescom", "mahadiscom", "tata power", "adani electricity",
            "water bill", "piped gas", "indane", "hp gas", "bharatgas", "cylinder", "broadband",
            "wifi", "wi-fi", "fiber", "recharge", "rent", "maintenance", "society", "insurance", "lic"
        ),
        ExpenseCategory.HEALTH to listOf(
            "apollo", "pharmeasy", "1mg", "tata 1mg", "medplus", "netmeds", "pharmacy",
            "chemist", "druggist", "medical", "hospital", "clinic", "doctor", "dental",
            "diagnostic", "pathlab", "lal path", "metropolis", "health", "eye care", "gym", "cult.fit"
        ),
        ExpenseCategory.ENTERTAINMENT to listOf(
            "netflix", "spotify", "prime video", "hotstar", "jiocinema", "sonyliv", "youtube",
            "bookmyshow", "pvr", "inox", "cinema", "movie", "theatre", "steam", "playstation",
            "gaming", "concert", "wonderla"
        ),
        ExpenseCategory.SHOPPING to listOf(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tatacliq", "croma",
            "reliance digital", "vijay sales", "zara", "h&m", "pantaloons", "westside", "zudio",
            "decathlon", "ikea", "lifestyle", "shoppers stop", "titan", "lenskart", "store", "mall"
        )
    )

    fun detectCategory(
        payeeName: String,
        note: String? = null,
        fallback: ExpenseCategory = ExpenseCategory.OTHER
    ): ExpenseCategory {
        val combined = "${payeeName.trim()} ${note.orEmpty().trim()}".lowercase(Locale.getDefault())
        if (combined.isBlank()) return fallback

        for ((category, keywords) in categoryKeywords) {
            if (keywords.any { keyword -> combined.contains(keyword) }) {
                return category
            }
        }
        return fallback
    }
}
