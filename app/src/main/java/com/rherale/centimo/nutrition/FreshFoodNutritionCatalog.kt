package com.rherale.centimo.nutrition

import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.NutrimentsPer100g
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition

/**
 * Catálogo offline (~95 entradas) de alimentos frescos y básicos españoles
 * con valores nutricionales de referencia (BEDCA/USDA) y clasificación NOVA 1.
 * Incluye guardarraíles explícitos para NO capturar productos procesados ni precocinados.
 */
object FreshFoodNutritionCatalog {

    private data class FreshEntry(
        val keywords: List<String>,
        val displayName: String,
        val foodGroup: DietaryFoodGroup,
        val nutriScoreGrade: String,
        val nutriments: NutrimentsPer100g,
        val micronutrients: List<String>,
        val requiredCategories: Set<ExpenseCategory>? = null
    )

    // Si aparece cualquiera de estos términos, el producto se considera potencialmente procesado
    // y debe ir a Open Food Facts en lugar de asumirse alimento fresco NOVA 1.
    private val PROCESSED_BLOCKLIST = listOf(
        "PIZZA", "CACHOPO", "BURGER", "HAMBURGUESA", "SALCHICHA", "CHORIZO", "FUET",
        "SALCHICHON", "JAMON YORK", "JAMON COCIDO", "PAVO BRASA", "CHOPPED", "MORTADELA",
        "EMBUTIDO", "PATE", "FOIE", "EMPANADA", "CROQUETA", "BOREK", "SALTEADO", "SALT.",
        "PREPARAD", "SALSA", "FRIT", "PRECOC", "RAVIOLI", "LASANA", "CANELON", "PIADINA",
        "GALLETA", "BOLLO", "PASTEL", "TARTA", "HELADO", "CHOCOLAT", "CACAO SOLUBLE",
        "AZUCAR", "REFRESCO", "COLA", "FANTA", "TONICA", "ZUMO", "NECTAR", "BATIDO",
        "SNACK", "CHIPS", "GUSANITOS", "PATATAS FRITAS", "PALOMITAS", "CALDO", "SOPA",
        "CONSERVA", "ESCABECHE", "ALIOLI", "MAYONESA", "KETCHUP", "MOSTAZA", "CERVEZA",
        "VINO", "LICOR", "GINEBRA", "RON", "WHISKY", "BIZCOCHO", "MAGDALENA", "CROISSANT",
        "DONUT", "CEREALES RELLENOS", "YOGUR GRIEGO AZUCARADO", "NATILLAS", "FLAN",
        "ARROZ CON LECHE", "PAN DE QUESO", "S/LACTOSA BATIDO", "SOJA VAINILLA"
    )

    private val ENTRIES: List<FreshEntry> = listOf(
        // FRUTAS
        FreshEntry(listOf("PINA NAT", "PIÑA NAT", "PINA RODAJAS", "PIÑA"), "Piña natural", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(50.0, 0.1, 0.0, 13.1, 9.9, 1.4, 0.5, 0.01), listOf("Vitamina C", "Manganeso", "Fibra")),
        FreshEntry(listOf("UVA BLANCA", "UVA NEGRA", "UVA RED", "UVAS"), "Uva fresca", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(69.0, 0.2, 0.1, 18.1, 15.5, 0.9, 0.7, 0.01), listOf("Potasio", "Polifenoles")),
        FreshEntry(listOf("PLATANO", "BANANA"), "Plátano", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(89.0, 0.3, 0.1, 22.8, 12.2, 2.6, 1.1, 0.01), listOf("Potasio", "Vitamina B6", "Fibra")),
        FreshEntry(listOf("MANZANA", "GOLDEN", "FUJI", "ROYAL GALA"), "Manzana fresca", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(52.0, 0.2, 0.0, 13.8, 10.4, 2.4, 0.3, 0.0), listOf("Fibra", "Vitamina C")),
        FreshEntry(listOf("NARANJA", "MANDARINA", "CLEMENTINA", "LIMON", "KIWI"), "Cítricos / Kiwi fresco", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(47.0, 0.2, 0.0, 11.7, 9.0, 2.4, 0.9, 0.0), listOf("Vitamina C", "Folatos", "Potasio")),
        FreshEntry(listOf("FRESA", "FRESON", "ARANDANO", "FRAMBUESA"), "Frutos rojos frescos", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(36.0, 0.3, 0.0, 7.7, 4.9, 2.0, 0.7, 0.0), listOf("Vitamina C", "Antioxidantes")),
        FreshEntry(listOf("AGUACATE"), "Aguacate fresco", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(160.0, 14.7, 2.1, 8.5, 0.7, 6.7, 2.0, 0.02), listOf("Potasio", "Vitamina E", "Fibra")),
        FreshEntry(listOf("PERA ", "PERA CONF", "MELOCOTON", "SANDIA", "MELON ", "CAQUI", "CEREZA"), "Fruta fresca de temporada", DietaryFoodGroup.FRUTAS, "a", NutrimentsPer100g(48.0, 0.2, 0.0, 11.5, 9.2, 2.1, 0.5, 0.0), listOf("Vitamina C", "Potasio")),

        // VERDURAS Y HORTALIZAS
        FreshEntry(listOf("ALCACHOFA"), "Alcachofa fresca", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(47.0, 0.2, 0.0, 10.5, 1.0, 5.4, 3.3, 0.2), listOf("Fibra prebiótica", "Potasio", "Folatos")),
        FreshEntry(listOf("BROCOLI", "COLIFLOR"), "Brócoli / Coliflor", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(34.0, 0.4, 0.1, 6.6, 1.7, 2.6, 2.8, 0.08), listOf("Vitamina C", "Vitamina K", "Folatos")),
        FreshEntry(listOf("ESPINACA", "ACELGA", "RUCULA", "CANONIGOS", "LECHUGA", "ENSALADA"), "Hoja verde / Lechuga", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(20.0, 0.3, 0.0, 3.3, 0.6, 2.0, 2.2, 0.1), listOf("Folatos", "Vitamina K", "Hierro")),
        FreshEntry(listOf("TOMATE ENSALADA", "TOMATE RAMA", "TOMATE PERA", "TOMATE CHERRY"), "Tomate fresco", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(18.0, 0.2, 0.0, 3.9, 2.6, 1.2, 0.9, 0.01), listOf("Licopeno", "Vitamina C", "Potasio")),
        FreshEntry(listOf("ZANAHORIA", "CALABACIN", "BERENJENA", "PIMIENTO", "PEPINO", "CEBOLLA", "AJO ", "PUERRO", "ESPARRAGO", "CHAMPI", "SETA "), "Verdura / Hortaliza fresca", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(28.0, 0.2, 0.0, 5.6, 2.5, 2.0, 1.2, 0.03), listOf("Fibra", "Potasio", "Vitamina A")),
        FreshEntry(listOf("PATATA", "BONIATO", "BATATA"), "Patata / Boniato fresco", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(77.0, 0.1, 0.0, 17.5, 0.8, 2.2, 2.0, 0.01), listOf("Potasio", "Vitamina B6")),
        FreshEntry(listOf("VERDURA", "JUDIA VERDE"), "Verdura fresca", DietaryFoodGroup.VERDURAS, "a", NutrimentsPer100g(31.0, 0.2, 0.0, 6.0, 2.0, 2.7, 1.8, 0.02), listOf("Fibra", "Folatos", "Vitamina C")),

        // LEGUMBRES
        FreshEntry(listOf("LENTEJA", "GARBANZO", "ALUBIA", "JUDIA BLANCA", "HABAS", "GUISANTE", "SOJA TEXTURIZADA"), "Legumbre natural", DietaryFoodGroup.LEGUMBRES, "a", NutrimentsPer100g(130.0, 1.2, 0.2, 20.0, 1.5, 7.6, 9.0, 0.05), listOf("Fibra", "Hierro vegetal", "Folatos", "Magnesio")),

        // PESCADO AZUL
        FreshEntry(listOf("SALMON", "SARDINA", "CABALLA", "BOQUERON", "ANCHOA FRESCA", "ATUN FRESCO", "BONITO", "TRUCHA"), "Pescado azul fresco", DietaryFoodGroup.PESCADO_AZUL, "a", NutrimentsPer100g(185.0, 10.5, 2.2, 0.0, 0.0, 0.0, 20.5, 0.15), listOf("Omega-3 (EPA/DHA)", "Vitamina D", "Vitamina B12")),

        // PESCADO BLANCO Y MARISCO
        FreshEntry(listOf("MERLUZA", "BACALAO", "LUBINA", "DORADA", "RAPE", "GALLO", "CALAMAR", "SEPIA", "PULPO", "GAMBA", "LANGOSTINO", "MEJILLON"), "Pescado blanco / Marisco", DietaryFoodGroup.PESCADO_BLANCO_MARISCO, "a", NutrimentsPer100g(90.0, 1.5, 0.3, 0.5, 0.0, 0.0, 18.5, 0.25), listOf("Yodo", "Selenio", "Proteína magra")),

        // AVES Y HUEVOS
        FreshEntry(listOf("HUEVO", "HUEVOS"), "Huevos frescos", DietaryFoodGroup.CARNES_BLANCAS_HUEVOS, "a", NutrimentsPer100g(143.0, 9.5, 3.1, 0.7, 0.4, 0.0, 12.6, 0.35), listOf("Colina", "Vitamina B12", "Vitamina D")),
        FreshEntry(listOf("PECHUGA", "POLLO", "CONTRAMUSLO", "ALITAS DE POLLO", "PAVO", "SOLOMILLO PAVO", "CONEJO"), "Carne blanca fresca", DietaryFoodGroup.CARNES_BLANCAS_HUEVOS, "a", NutrimentsPer100g(120.0, 2.8, 0.8, 0.0, 0.0, 0.0, 22.8, 0.16), listOf("Proteína magra", "Vitamina B6", "Niacina")),

        // CARNES ROJAS FRESCAS
        FreshEntry(listOf("ENTRECOT", "CHULETON", "TERNERA", "VACA ", "ANOJO", "AÑOJO", "OSSO-BUCO", "OSOBUCO", "SOLOMILLO TERNERA", "LOMO CERDO", "CARNE PICADA"), "Carne roja fresca", DietaryFoodGroup.CARNES_ROJAS_PROCESADAS, "b", NutrimentsPer100g(175.0, 9.5, 3.8, 0.0, 0.0, 0.0, 21.5, 0.16), listOf("Hierro hemo", "Zinc", "Vitamina B12")),

        // FRUTOS SECOS NATURALES Y CEREALES INTEGRALES
        FreshEntry(listOf("ALMENDRA NATURAL", "ALMENDRAS", "NUEZ", "NUECES", "AVELLANA", "ANACARDO NATURAL", "PISTACHO NATURAL", "MIX DE FRUTOS SECOS", "FRUTOS SECOS NAT"), "Frutos secos al natural", DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS, "a", NutrimentsPer100g(600.0, 52.0, 4.5, 16.0, 4.2, 9.5, 20.0, 0.02), listOf("Magnesio", "Vitamina E", "Grasas insaturadas")),
        FreshEntry(listOf("AVENA", "COPOS AVENA", "QUINOA", "PAN INTEGRAL", "ARROZ INTEGRAL", "PASTA INTEGRAL"), "Cereal integral", DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS, "a", NutrimentsPer100g(355.0, 4.5, 0.8, 63.0, 1.5, 9.0, 12.5, 0.05), listOf("Fibra soluble", "Magnesio", "Vitaminas B")),

        // GRASAS SALUDABLES
        FreshEntry(listOf("ACEITE OLIVA VIRGEN", "ACEITE DE OLIVA VIRGEN", "AOVE"), "Aceite de oliva virgen extra", DietaryFoodGroup.GRASAS_SALUDABLES, "b", NutrimentsPer100g(884.0, 100.0, 14.0, 0.0, 0.0, 0.0, 0.0, 0.0), listOf("Vitamina E", "Polifenoles", "Ácido oleico")),

        // LÁCTEOS BÁSICOS
        FreshEntry(listOf("LECHE ENTERA", "LECHE SEMI", "LECHE DESNATADA", "LECHE FRESCA"), "Leche natural", DietaryFoodGroup.LACTEOS, "b", NutrimentsPer100g(47.0, 1.6, 1.0, 4.8, 4.8, 0.0, 3.2, 0.12), listOf("Calcio", "Vitamina B12")),
        FreshEntry(listOf("YOGUR NATURAL", "KEFIR NATURAL"), "Yogur / Kéfir natural", DietaryFoodGroup.LACTEOS, "a", NutrimentsPer100g(60.0, 3.0, 1.9, 4.5, 4.5, 0.0, 4.0, 0.13), listOf("Calcio", "Probióticos")),

        // AGUA E INFUSIONES
        FreshEntry(listOf("AGUA MINERAL", "AGUA CONSUM", "AGUA 1,5L", "AGUA 1.5L", "AGUA 5L", "AGUA FONTVELLA", "AGUA BEZOYA", "AGUA LANJARON", "AGUA CORTES"), "Agua mineral natural", DietaryFoodGroup.AGUA_BEBIDAS, "a", NutrimentsPer100g(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), emptyList(), requiredCategories = setOf(ExpenseCategory.BEBIDAS)),
        FreshEntry(listOf("TE VERDE", "MANZANILLA", "TILA", "INFUSION"), "Infusión / Té sin azúcar", DietaryFoodGroup.AGUA_BEBIDAS, "a", NutrimentsPer100g(1.0, 0.0, 0.0, 0.2, 0.0, 0.0, 0.0, 0.0), listOf("Polifenoles"))
    )

    fun match(
        merchantName: String,
        rawName: String,
        normalizedName: String,
        category: ExpenseCategory
    ): ProductNutrition? {
        if (!category.isFoodCategory) return null

        val combined = " " + normalizeForSearch("$rawName $normalizedName") + " "
        if (PROCESSED_BLOCKLIST.any { it in combined }) {
            return null
        }

        val entry = ENTRIES.firstOrNull { spec ->
            (spec.requiredCategories == null || category in spec.requiredCategories) &&
                spec.keywords.any { kw ->
                    val cleanKw = normalizeForSearch(kw)
                    val targetKw = if (kw.startsWith(" ") && kw.endsWith(" ")) " $cleanKw "
                    else if (kw.startsWith(" ")) " $cleanKw"
                    else if (kw.endsWith(" ")) "$cleanKw "
                    else cleanKw
                    targetKw in combined
                }
        } ?: return null

        val matchKey = NutritionKeys.matchKey(merchantName, normalizedName)
        return HealthScoreCalculator.calculate(
            matchKey = matchKey,
            matchedProductName = entry.displayName,
            matchedBrand = "Producto fresco / básico",
            nutriScoreGrade = entry.nutriScoreGrade,
            novaGroup = 1,
            ecoScoreGrade = if (entry.foodGroup == DietaryFoodGroup.CARNES_ROJAS_PROCESADAS) "c" else "a",
            nutriments = entry.nutriments,
            foodGroup = entry.foodGroup,
            keyMicronutrients = entry.micronutrients,
            source = NutritionSource.OFFLINE_FRESH,
            confidence = MatchConfidence.HIGH
        )
    }

    fun classifyFoodGroup(
        normalizedName: String,
        category: ExpenseCategory,
        categoriesTags: List<String> = emptyList(),
        novaGroup: Int? = null
    ): DietaryFoodGroup {
        val norm = normalizeForSearch(normalizedName).lowercase()
        val tags = categoriesTags.joinToString(" ").lowercase()

        return when {
            "salmon" in norm || "sardina" in norm || "caballa" in norm || "atun" in norm ||
                "boqueron" in norm || "oily-fish" in tags || "sardines" in tags || "salmons" in tags ->
                DietaryFoodGroup.PESCADO_AZUL
            "legum" in tags || "lentil" in tags || "chickpea" in tags || "beans" in tags ||
                "lenteja" in norm || "garbanzo" in norm || "alubia" in norm || "hummus" in norm ->
                DietaryFoodGroup.LEGUMBRES
            "olive-oil" in tags || "aceite de oliva" in norm -> DietaryFoodGroup.GRASAS_SALUDABLES
            "egg" in tags || "huevo" in norm || "poultry" in tags || "chicken" in tags ||
                "pollo" in norm || "pavo" in norm -> DietaryFoodGroup.CARNES_BLANCAS_HUEVOS
            "fish" in tags || "seafood" in tags || "merluza" in norm || "bacalao" in norm ||
                "gamba" in norm || "calamar" in norm -> DietaryFoodGroup.PESCADO_BLANCO_MARISCO
            "nuts" in tags || "whole" in tags || "integral" in norm || "avena" in norm ||
                "almendra" in norm || "nuez" in norm -> DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS
            "vegetable" in tags || "ensalada" in norm || "verdura" in norm || "alcachofa" in norm ||
                "espinaca" in norm -> DietaryFoodGroup.VERDURAS
            "fruit" in tags || category == ExpenseCategory.FRUTAS_VERDURAS -> {
                if ("fruta" in norm || "pina" in norm || "uva" in norm || "manzana" in norm ||
                    "platano" in norm || "naranja" in norm || "fresa" in norm || "fruit" in tags) {
                    DietaryFoodGroup.FRUTAS
                } else {
                    DietaryFoodGroup.VERDURAS
                }
            }
            "dairies" in tags || "cheese" in tags || "yogurt" in tags || "milk" in tags ||
                category == ExpenseCategory.LACTEOS_HUEVOS -> DietaryFoodGroup.LACTEOS
            "processed-meat" in tags || "red-meat" in tags || "beef" in tags || "pork" in tags ||
                "jamon" in norm || "fuet" in norm || "chorizo" in norm || "entrecot" in norm ||
                "vaca" in norm || "ternera" in norm || category == ExpenseCategory.CARNICERIA_PESCADERIA ->
                DietaryFoodGroup.CARNES_ROJAS_PROCESADAS
            "water" in tags || ("agua" in norm && "azucar" !in norm && "con gas sabor" !in norm) ->
                DietaryFoodGroup.AGUA_BEBIDAS
            novaGroup == 4 || category == ExpenseCategory.PLATOS_PREPARADOS ||
                category == ExpenseCategory.SNACKS_DULCES || category == ExpenseCategory.BEBIDAS ->
                DietaryFoodGroup.ULTRAPROCESADOS_DULCES
            category == ExpenseCategory.PANADERIA_BOLLERIA -> {
                if ("integral" in norm) DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS
                else DietaryFoodGroup.ULTRAPROCESADOS_DULCES
            }
            else -> DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS
        }
    }

    fun normalizeForSearch(text: String): String {
        return text.uppercase()
            .replace("Á", "A").replace("É", "E").replace("Í", "I")
            .replace("Ó", "O").replace("Ú", "U").replace("Ü", "U")
            .replace("Ñ", "N")
            .replace("Ã", "N")
            .replace(Regex("""[^\w\s./-]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
