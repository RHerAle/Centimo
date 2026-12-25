package com.rherale.centimo.domain

data class NormalizedStoreInfo(
    val merchantName: String,
    val storeBranch: String,
    val storeAddress: String,
    val city: String,
    val receiptType: ReceiptType
)

/**
 * Normaliza comercios y ubicaciones físicas reales en Valencia / área metropolitana,
 * descartando sedes fiscales impresas al pie (Silla para Consum, Madrid para ECI y Alcampo,
 * o razón social de franquicia como Veroda Express en Carrefour Express).
 */
object ValenciaStoreNormalizer {

    private val hqKeywords = listOf(
        "ALGINET",
        "SILLA",
        "HERMOSILLA",
        "MADRID",
        "SANTIAGO DE COMPOSTELA",
        "28009",
        "28029",
        "46460"
    )

    fun normalize(
        merchantName: String?,
        storeBranch: String?,
        storeAddress: String?,
        city: String?,
        rawOcrText: String,
        detectedType: ReceiptType? = null
    ): NormalizedStoreInfo {
        val ocrUpper = rawOcrText.uppercase()
        val merchantUpper = (merchantName ?: "").uppercase()

        return when {
            isConsum(merchantUpper, ocrUpper) -> normalizeConsum(storeBranch, storeAddress, city, rawOcrText)
            isMercadona(merchantUpper, ocrUpper) -> normalizeMercadona(storeBranch, storeAddress, city, rawOcrText)
            isElCorteIngles(merchantUpper, ocrUpper) -> normalizeElCorteIngles(storeBranch, storeAddress, city, rawOcrText, detectedType)
            isAlcampo(merchantUpper, ocrUpper) -> normalizeAlcampo(storeBranch, storeAddress, city, rawOcrText)
            isCarrefour(merchantUpper, ocrUpper) -> normalizeCarrefour(merchantUpper, storeBranch, storeAddress, city, rawOcrText)
            isLidl(merchantUpper, ocrUpper) -> normalizeLidl(storeBranch, storeAddress, city, rawOcrText)
            isCarnesVarea(merchantUpper, ocrUpper) -> normalizeCarnesVarea(storeBranch, storeAddress, city, rawOcrText)
            isGasStation(merchantUpper, ocrUpper) -> normalizeGasStation(merchantName, storeBranch, storeAddress, city, rawOcrText)
            isPharmacy(merchantUpper, ocrUpper) -> normalizePharmacy(merchantName, storeBranch, storeAddress, city, rawOcrText)
            isBarOrRestaurant(merchantUpper, ocrUpper) -> normalizeBarRestaurant(merchantName, storeBranch, storeAddress, city, rawOcrText)
            else -> normalizeGeneric(merchantName, storeBranch, storeAddress, city, detectedType ?: ReceiptType.SUPERMERCADO)
        }
    }

    private fun isConsum(merchantUpper: String, ocrUpper: String): Boolean =
        Regex("""\bCONSUM\b""").containsMatchIn(merchantUpper) ||
            Regex("""\bCONSUM\b""").containsMatchIn(ocrUpper) ||
            "JUNTOS ES COOPERATIVA" in ocrUpper

    private fun isMercadona(merchantUpper: String, ocrUpper: String): Boolean =
        "MERCADONA" in merchantUpper || "MERCADONA" in ocrUpper || "A-46103834" in ocrUpper

    private fun isElCorteIngles(merchantUpper: String, ocrUpper: String): Boolean =
        "CORTE INGL" in merchantUpper || "CORTE INGL" in ocrUpper || "A-28017895" in ocrUpper

    private fun isAlcampo(merchantUpper: String, ocrUpper: String): Boolean =
        "ALCAMPO" in merchantUpper || "ALCAMPO" in ocrUpper || "A28581882" in ocrUpper

    private fun isCarrefour(merchantUpper: String, ocrUpper: String): Boolean =
        "CARREFOUR" in merchantUpper || "CARREFOUR" in ocrUpper || "VERODA EXPRESS" in ocrUpper || "A28425270" in ocrUpper

    private fun isLidl(merchantUpper: String, ocrUpper: String): Boolean =
        "LIDL" in merchantUpper || "LIDL" in ocrUpper || "A60195278" in ocrUpper

    private fun isCarnesVarea(merchantUpper: String, ocrUpper: String): Boolean =
        "CARNES VAREA" in merchantUpper || "CARNES VAREA" in ocrUpper || "B-96058862" in ocrUpper

    private fun isGasStation(merchantUpper: String, ocrUpper: String): Boolean =
        listOf("REPSOL", "CEPSA", "MOEVE", "GALP", "PLENOIL", "BALLENOIL", "PETROPRIX", "ESTACION DE SERVICIO", "ESTACIÓN DE SERVICIO")
            .any { it in merchantUpper || it in ocrUpper } ||
            Regex("""\bBP\b""").containsMatchIn(merchantUpper) ||
            Regex("""\bBP\b""").containsMatchIn(ocrUpper)

    private fun isPharmacy(merchantUpper: String, ocrUpper: String): Boolean =
        listOf("FARMACIA", "PARAFARMACIA", "LCDA.", "LCDO.").any { it in merchantUpper || it in ocrUpper }

    private fun isBarOrRestaurant(merchantUpper: String, ocrUpper: String): Boolean {
        val mClean = java.text.Normalizer.normalize(merchantUpper, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        val oClean = java.text.Normalizer.normalize(ocrUpper, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        val keywords = listOf(
            "RESTAURANTE", "CAFETERIA", "CERVECERIA", "TABERNA", "MESON", "ASADOR",
            "PIZZERIA", "HAMBURGUESERIA", "TAPAS", "GASTROBAR", "KEBAB", "SUSHI",
            "HELADERIA", "CHURRERIA", "COMENSALES", "MESA:", "MESA "
        )
        return keywords.any { it in mClean || it in oClean } ||
            Regex("""\bBAR\b""").containsMatchIn(mClean) ||
            Regex("""(?m)^\s*BAR\s+\S+""").containsMatchIn(oClean)
    }

    private fun normalizeConsum(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val branchRegex = Regex("""(?im)^\s*(\d{2,4}\s*-\s*[A-ZÁÉÍÓÚÑa-záéíóúñ.\s]{2,35})\s*$""")
        val detectedBranch = branchRegex.find(rawOcrText)?.groupValues?.get(1)?.trim()
            ?: cleanIfNotHq(branch)
            ?: "Consum"

        val cleanBranch = detectedBranch.replace(Regex("""\s+"""), " ")
        val cleanedAddress = cleanIfNotHq(address)
            ?.takeUnless { it.equals(cleanBranch, ignoreCase = true) }
            ?: inferConsumAddressFromBranch(cleanBranch)

        val resolvedCity = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia")

        return NormalizedStoreInfo(
            merchantName = "Consum",
            storeBranch = cleanBranch,
            storeAddress = cleanedAddress,
            city = resolvedCity,
            receiptType = ReceiptType.SUPERMERCADO
        )
    }

    private fun inferConsumAddressFromBranch(branch: String): String {
        val m = Regex("""^(\d{2,4})\s*-\s*(.+)$""").find(branch)
        return if (m != null) {
            val code = m.groupValues[1]
            val name = m.groupValues[2].removePrefix("V.").removePrefix("V ").trim()
            if (name.equals("Serpis", ignoreCase = true)) {
                "C/ Serpis (Tienda $code)"
            } else {
                "$name (Tienda $code)"
            }
        } else {
            branch
        }
    }

    private fun normalizeMercadona(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val streetLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            (u.startsWith("AV") || u.startsWith("C/") || u.startsWith("C ") || u.startsWith("CL ") || u.startsWith("PL") || "BLASCO" in u) &&
                !isHqAddress(u) && "MERCADONA" !in u
        }
        val cpCityLine = lines.firstOrNull { Regex("""^\d{5}\s+.+""").matches(it) && !isHqAddress(it.uppercase()) }

        val resolvedAddress = cleanIfNotHq(address)?.takeIf { it.length > 4 }
            ?: listOfNotNull(streetLine?.let(::formatSpanishAddress), cpCityLine?.substringBefore(" ")?.takeIf { it.length == 5 })
                .joinToString(", ")
                .ifBlank { "Av. Blasco Ibáñez, 81" }

        val resolvedCity = resolveValenciaCity(
            cpCityLine?.substringAfter(" ") ?: cleanIfNotHq(city),
            rawOcrText,
            defaultCity = "Valencia"
        )
        val resolvedBranch = cleanIfNotHq(branch)
            ?.takeIf { it.isNotBlank() && !it.equals("Mercadona", ignoreCase = true) }
            ?: streetLine?.let(::formatSpanishAddress)
            ?: resolvedAddress

        return NormalizedStoreInfo(
            merchantName = "Mercadona",
            storeBranch = resolvedBranch,
            storeAddress = formatSpanishAddress(resolvedAddress),
            city = resolvedCity,
            receiptType = ReceiptType.SUPERMERCADO
        )
    }

    private fun normalizeElCorteIngles(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String,
        detectedType: ReceiptType?
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val centerLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            ("VALENCIA" in u || "SOROLLA" in u || "FRANCIA" in u || "COLON" in u || "COLÓN" in u || "NUEVO CENTRO" in u) &&
                !isHqAddress(u) &&
                "DOM." !in u &&
                !u.startsWith("C/") &&
                !u.startsWith("AV")
        }
        val streetLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            (u.startsWith("C/") || u.startsWith("AV") || "PINTOR" in u || "MAELLA" in u || "COLON" in u || "COLÓN" in u) &&
                !isHqAddress(u) &&
                line != centerLine
        }

        val resolvedBranch = cleanIfNotHq(branch)
            ?.takeIf { it.isNotBlank() && "CORTE INGL" !in it.uppercase() }
            ?: centerLine?.substringBefore("-")?.trim()?.let(::titleCaseSpanish)
            ?: "Valencia"

        val resolvedAddress = cleanIfNotHq(address)
            ?.takeIf { it.isNotBlank() }
            ?: streetLine?.let(::formatSpanishAddress)
            ?: resolvedBranch

        val type = when {
            detectedType != null && detectedType != ReceiptType.SUPERMERCADO -> detectedType
            "SOUQUETS" in rawOcrText.uppercase() || "CALCETIN" in rawOcrText.uppercase() || "ROPA" in rawOcrText.uppercase() -> ReceiptType.TIENDA_ROPA
            "AIRTAG" in rawOcrText.uppercase() || "FUNDA" in rawOcrText.uppercase() -> ReceiptType.BAZAR_HOGAR
            else -> ReceiptType.BAZAR_HOGAR
        }

        return NormalizedStoreInfo(
            merchantName = "El Corte Inglés",
            storeBranch = resolvedBranch,
            storeAddress = formatSpanishAddress(resolvedAddress),
            city = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = type
        )
    }

    private fun normalizeAlcampo(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val ocrUpper = rawOcrText.uppercase()
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val estabLine = lines.firstOrNull { "ESTABLECIMIENTO" in it.uppercase() }
            ?.substringAfter(":")?.trim()
        val locLine = lines.firstOrNull { "LOCALIDAD" in it.uppercase() }
            ?.substringAfter(":")?.trim()

        val resolvedBranch = cleanIfNotHq(branch)
            ?.takeIf { it.isNotBlank() }
            ?: estabLine?.let(::titleCaseSpanish)
            ?: if ("ALBORAYA" in ocrUpper) "Alcampo Alboraya" else "Alcampo"

        val resolvedAddress = cleanIfNotHq(address)
            ?.takeIf { it.isNotBlank() }
            ?: locLine?.let(::titleCaseSpanish)
            ?: if ("ALBORAYA" in ocrUpper) "46128 Alboraya" else ""

        val resolvedCity = when {
            "ALBORAYA" in ocrUpper || "ALBORAYA" in (city ?: "").uppercase() -> "Alboraya"
            else -> resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia")
        }

        return NormalizedStoreInfo(
            merchantName = "Alcampo",
            storeBranch = resolvedBranch,
            storeAddress = resolvedAddress,
            city = resolvedCity,
            receiptType = ReceiptType.SUPERMERCADO
        )
    }

    private fun normalizeCarrefour(
        merchantUpper: String,
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val ocrUpper = rawOcrText.uppercase()
        val isExpress = "EXPRESS" in merchantUpper || "EXPRESS" in ocrUpper
        val merchant = if (isExpress) "Carrefour Express" else "Carrefour"

        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val streetLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            (u.startsWith("C/") || u.startsWith("AV") || "RAMON LLULL" in u || "ALFAFAR" in u) &&
                !isHqAddress(u) &&
                "VERODA" !in u
        }

        val resolvedCity = when {
            "ALFAFAR" in ocrUpper || "ALFAFAR" in (city ?: "").uppercase() || "ALFAFAR" in (branch ?: "").uppercase() -> "Alfafar"
            else -> resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia")
        }

        val cleanBranch = cleanIfNotHq(branch)
            ?.takeIf { it.isNotBlank() && "VERODA" !in it.uppercase() && "CARREFOUR" !in it.uppercase() }
            ?: when {
                "ALFAFAR" in ocrUpper -> "Alfafar"
                streetLine != null -> formatSpanishAddress(streetLine.substringBefore(" - "))
                else -> merchant
            }

        val cleanAddress = cleanIfNotHq(address)
            ?.takeIf { it.isNotBlank() && "VERODA" !in it.uppercase() }
            ?: streetLine?.substringBefore(" - ")?.let(::formatSpanishAddress)
            ?: if (resolvedCity == "Alfafar") "Alfafar" else ""

        return NormalizedStoreInfo(
            merchantName = merchant,
            storeBranch = cleanBranch,
            storeAddress = cleanAddress,
            city = resolvedCity,
            receiptType = ReceiptType.SUPERMERCADO
        )
    }

    private fun normalizeLidl(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val streetLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            (u.startsWith("AV") || u.startsWith("C/") || "PUERTO" in u) && !isHqAddress(u)
        }
        val cpLine = lines.firstOrNull { Regex("""^\d{5}\s+.+""").matches(it) && !isHqAddress(it.uppercase()) }

        val resolvedAddress = cleanIfNotHq(address)?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(streetLine, cpLine?.substringBefore(" "))
                .joinToString(", ")
                .ifBlank { "Avd. Puerto, 189, 46022" }

        val resolvedBranch = cleanIfNotHq(branch)
            ?.takeIf { it.isNotBlank() && !it.equals("Lidl", ignoreCase = true) }
            ?: streetLine
            ?: resolvedAddress

        return NormalizedStoreInfo(
            merchantName = "Lidl",
            storeBranch = formatSpanishAddress(resolvedBranch),
            storeAddress = formatSpanishAddress(resolvedAddress),
            city = resolveValenciaCity(cpLine?.substringAfter(" ") ?: cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = ReceiptType.SUPERMERCADO
        )
    }

    private fun normalizeCarnesVarea(
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val streetLine = lines.firstOrNull {
            val u = it.uppercase()
            (u.startsWith("C/") || "EXPLORADOR" in u) && !isHqAddress(u)
        }
        val resolvedAddress = cleanIfNotHq(address)?.takeIf { it.isNotBlank() }
            ?: streetLine?.substringBefore("-")?.trim()?.let(::formatSpanishAddress)
            ?: "C/ Explorador Andrés, 39"

        return NormalizedStoreInfo(
            merchantName = "Carnes Varea",
            storeBranch = cleanIfNotHq(branch)?.takeIf { it.isNotBlank() } ?: resolvedAddress,
            storeAddress = formatSpanishAddress(resolvedAddress),
            city = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = ReceiptType.CARNICERIA_MERCADO
        )
    }

    private fun normalizeGasStation(
        merchantName: String?,
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val u = rawOcrText.uppercase()
        val brand = when {
            "REPSOL" in u -> "Repsol"
            "CEPSA" in u -> "Cepsa"
            "MOEVE" in u -> "Moeve"
            "PLENOIL" in u -> "Plenoil"
            "BALLENOIL" in u -> "Ballenoil"
            "PETROPRIX" in u -> "Petroprix"
            "GALP" in u -> "Galp"
            Regex("""\bBP\b""").containsMatchIn(u) -> "BP"
            else -> cleanIfNotHq(merchantName) ?: "Gasolinera"
        }
        val street = extractGenericStreet(rawOcrText)
        val resolvedAddress = cleanIfNotHq(address) ?: street.orEmpty()
        return NormalizedStoreInfo(
            merchantName = brand,
            storeBranch = cleanIfNotHq(branch)?.takeIf { !it.equals(brand, ignoreCase = true) } ?: resolvedAddress,
            storeAddress = formatSpanishAddress(resolvedAddress),
            city = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = ReceiptType.GASOLINERA
        )
    }

    private fun normalizePharmacy(
        merchantName: String?,
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val headerName = lines.firstOrNull { "FARMACIA" in it.uppercase() || "PARAFARMACIA" in it.uppercase() }
        val street = extractGenericStreet(rawOcrText)
        return NormalizedStoreInfo(
            merchantName = cleanIfNotHq(merchantName) ?: headerName?.let(::titleCaseSpanish) ?: "Farmacia",
            storeBranch = cleanIfNotHq(branch) ?: street.orEmpty(),
            storeAddress = cleanIfNotHq(address)?.let(::formatSpanishAddress) ?: street?.let(::formatSpanishAddress) ?: "",
            city = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = ReceiptType.FARMACIA
        )
    }

    private fun normalizeBarRestaurant(
        merchantName: String?,
        branch: String?,
        address: String?,
        city: String?,
        rawOcrText: String
    ): NormalizedStoreInfo {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val firstHeader = lines.firstOrNull { line ->
            val lu = line.uppercase()
            !isHqAddress(lu) && line.length >= 3 && !Regex("""^[\d\s/.,:-]+$""").matches(line) &&
                listOf("FACTURA", "TICKET", "NIF", "CIF", "TEL", "MESA", "COMENSALES", "CAMARERO", "PROFORMA", "CUENTA", "COMANDA", "SERVICIO").none { it in lu }
        }
        val resolvedMerchant = cleanIfNotHq(merchantName)
            ?: firstHeader?.let { if (it == it.uppercase()) titleCaseSpanish(it) else it }
            ?: "Restaurante / Bar"
        val street = extractGenericStreet(rawOcrText)
        return NormalizedStoreInfo(
            merchantName = resolvedMerchant,
            storeBranch = cleanIfNotHq(branch) ?: street.orEmpty(),
            storeAddress = cleanIfNotHq(address)?.let(::formatSpanishAddress) ?: street?.let(::formatSpanishAddress) ?: "",
            city = resolveValenciaCity(cleanIfNotHq(city), rawOcrText, defaultCity = "Valencia"),
            receiptType = ReceiptType.RESTAURANTE_BAR
        )
    }

    private fun extractGenericStreet(rawOcrText: String): String? {
        val streetRegex = Regex("""(?im)^(?:C/|CALLE|AV\.?|AVDA\.?|AVENIDA|PLAZA|PZA\.?|CTRA\.?|PASEO)\s+.+$""")
        return rawOcrText.lines()
            .map { it.trim() }
            .firstOrNull { line -> streetRegex.matches(line) && !isHqAddress(line.uppercase()) }
    }

    private fun normalizeGeneric(
        merchantName: String?,
        storeBranch: String?,
        storeAddress: String?,
        city: String?,
        type: ReceiptType
    ): NormalizedStoreInfo {
        val cleanMerchant = merchantName?.trim()?.takeIf { it.isNotBlank() } ?: "Comercio"
        return NormalizedStoreInfo(
            merchantName = cleanMerchant,
            storeBranch = cleanIfNotHq(storeBranch) ?: "",
            storeAddress = cleanIfNotHq(storeAddress)?.let(::formatSpanishAddress) ?: "",
            city = normalizeCityName(cleanIfNotHq(city) ?: "Valencia"),
            receiptType = type
        )
    }

    private fun isHqAddress(upperText: String): Boolean =
        hqKeywords.any { it in upperText }

    private fun cleanIfNotHq(value: String?): String? {
        val v = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (isHqAddress(v.uppercase())) null else v
    }

    private fun resolveValenciaCity(candidate: String?, rawOcrText: String, defaultCity: String): String {
        val c = candidate?.trim()?.takeIf { it.isNotBlank() }
        if (c != null) return normalizeCityName(c)
        val u = rawOcrText.uppercase()
        return when {
            "ALBORAYA" in u -> "Alboraya"
            "ALFAFAR" in u -> "Alfafar"
            "VALÈNCIA" in u || "VALENCIA" in u -> "Valencia"
            else -> defaultCity
        }
    }

    fun normalizeCityName(raw: String): String {
        val t = raw.trim().replace(Regex("""^\d{5}\s*"""), "")
        return when {
            t.equals("VALÈNCIA", ignoreCase = true) || t.equals("VALENCIA", ignoreCase = true) -> "Valencia"
            t.equals("ALBORAYA", ignoreCase = true) -> "Alboraya"
            t.equals("ALFAFAR", ignoreCase = true) -> "Alfafar"
            else -> titleCaseSpanish(t)
        }
    }

    private fun formatSpanishAddress(raw: String): String {
        val trimmed = raw.trim().replace(Regex("""\s+"""), " ")
        return if (trimmed == trimmed.uppercase()) titleCaseSpanish(trimmed) else trimmed
    }

    private fun titleCaseSpanish(input: String): String {
        val lowercaseWords = setOf("de", "del", "la", "el", "y", "en", "los", "las")
        return input.lowercase()
            .split(Regex("""\s+"""))
            .mapIndexed { idx, word ->
                when {
                    word.startsWith("c/") -> "C/" + word.removePrefix("c/").replaceFirstChar { it.uppercase() }
                    idx > 0 && word in lowercaseWords -> word
                    else -> word.replaceFirstChar { it.uppercase() }
                }
            }
            .joinToString(" ")
    }
}
