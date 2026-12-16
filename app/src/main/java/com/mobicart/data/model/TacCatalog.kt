package com.mobicart.data.model

/**
 * Local offline Type Allocation Code (TAC - first 8 digits of 15-digit IMEI) catalog
 * plus Luhn IMEI check-digit validation and manual dropdown options.
 */
object TacCatalog {

    val brands = listOf(
        "Apple", "Samsung", "OnePlus", "Xiaomi", "Redmi",
        "Vivo", "Oppo", "Realme", "Google", "Nothing", "Motorola"
    )

    val ramOptions = listOf("4 GB", "6 GB", "8 GB", "12 GB", "16 GB")
    val storageOptions = listOf("64 GB", "128 GB", "256 GB", "512 GB", "1 TB")
    val colorOptions = listOf(
        "Black", "White", "Silver", "Space Gray", "Midnight",
        "Starlight", "Blue", "Natural Titanium", "Desert Titanium",
        "Green", "Purple", "Gold", "Burgundy"
    )

    val builtInSpecs: List<TacSpec> = listOf(
        TacSpec("35678911", "35678911", "Apple", "iPhone 15 Pro", "8 GB", "256 GB", "Natural Titanium", 68000.0, 84000.0),
        TacSpec("35891215", "35891215", "Apple", "iPhone 15", "6 GB", "128 GB", "Black", 46000.0, 56500.0),
        TacSpec("35482914", "35482914", "Apple", "iPhone 14", "6 GB", "128 GB", "Midnight", 35000.0, 44500.0),
        TacSpec("35390113", "35390113", "Apple", "iPhone 13", "4 GB", "128 GB", "Starlight", 28000.0, 36000.0),
        TacSpec("35982124", "35982124", "Samsung", "Galaxy S24 Ultra", "12 GB", "256 GB", "Black", 65000.0, 82000.0),
        TacSpec("35771223", "35771223", "Samsung", "Galaxy S23 5G", "8 GB", "256 GB", "Green", 32000.0, 42000.0),
        TacSpec("35664454", "35664454", "Samsung", "Galaxy A54 5G", "8 GB", "128 GB", "Awesome Violet", 16000.0, 22500.0),
        TacSpec("86914506", "86914506", "OnePlus", "OnePlus 12", "12 GB", "256 GB", "Flowy Emerald", 38000.0, 48000.0),
        TacSpec("86832105", "86832105", "OnePlus", "OnePlus 11R 5G", "8 GB", "128 GB", "Sonic Black", 20000.0, 27000.0),
        TacSpec("86741106", "86741106", "OnePlus", "Nord CE 4 5G", "8 GB", "128 GB", "Dark Chrome", 14500.0, 19500.0),
        TacSpec("86452205", "86452205", "Xiaomi", "Redmi Note 13 Pro", "8 GB", "256 GB", "Midnight Black", 14000.0, 19000.0),
        TacSpec("86591006", "86591006", "Vivo", "V30 Pro 5G", "8 GB", "256 GB", "Andaman Blue", 23000.0, 31000.0),
        TacSpec("86210906", "86210906", "Oppo", "Reno 11 5G", "8 GB", "128 GB", "Wave Green", 16500.0, 22500.0),
        TacSpec("86330806", "86330806", "Realme", "12 Pro+ 5G", "8 GB", "256 GB", "Submarine Blue", 17000.0, 23500.0),
        TacSpec("35512008", "35512008", "Google", "Pixel 8", "8 GB", "128 GB", "Obsidian", 34000.0, 44000.0),
        TacSpec("35499802", "35499802", "Nothing", "Phone (2)", "12 GB", "256 GB", "Dark Grey", 24000.0, 31500.0)
    )

    fun lookupByImei(imei: String, remoteSpecs: List<TacSpec> = emptyList()): TacSpec? {
        val digits = imei.filter { it.isDigit() }
        if (digits.length < 8) return null
        val tac = digits.substring(0, 8)
        return remoteSpecs.firstOrNull { it.tac == tac }
            ?: builtInSpecs.firstOrNull { it.tac == tac }
    }

    fun isValidImeiFormat(imei: String): Boolean {
        val digits = imei.filter { it.isDigit() }
        return digits.length == 15
    }

    fun isValidLuhnImei(imei: String): Boolean {
        val digits = imei.filter { it.isDigit() }
        if (digits.length != 15) return false
        var sum = 0
        for (i in 0 until 15) {
            var d = digits[i] - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }

    /**
     * Generates a valid 15-digit IMEI for a given 8-digit TAC (helpful for Demo Scan Simulator & tests).
     */
    fun generateValidImeiForTac(tac: String, serial6: String = "102030"): String {
        val prefix14 = (tac.filter { it.isDigit() }.take(8).padEnd(8, '0')) +
            (serial6.filter { it.isDigit() }.take(6).padEnd(6, '1'))
        var sum = 0
        for (i in 0 until 14) {
            var d = prefix14[i] - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        val checkDigit = (10 - (sum % 10)) % 10
        return prefix14 + checkDigit
    }
}
