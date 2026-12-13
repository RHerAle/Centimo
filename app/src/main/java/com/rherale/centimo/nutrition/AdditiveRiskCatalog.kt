package com.rherale.centimo.nutrition

import com.rherale.centimo.domain.AdditiveFinding
import com.rherale.centimo.domain.AdditiveRiskLevel

object AdditiveRiskCatalog {

    private data class AdditiveSpec(
        val nameEs: String,
        val risk: AdditiveRiskLevel,
        val noteEs: String
    )

    private val specs: Map<String, AdditiveSpec> = mapOf(
        // Riesgo alto (colorantes azoicos, nitritos/nitratos, antioxidantes sintéticos controvertidos, edulcorantes cuestionados)
        "E102" to AdditiveSpec("Tartrazina", AdditiveRiskLevel.HIGH, "Colorante azoico asociado a hiperactividad infantil."),
        "E104" to AdditiveSpec("Amarillo de quinoleína", AdditiveRiskLevel.HIGH, "Colorante sintético evitado en niños."),
        "E110" to AdditiveSpec("Amarillo ocaso FCF", AdditiveRiskLevel.HIGH, "Colorante azoico potencialmente alergénico."),
        "E122" to AdditiveSpec("Azorrubina / Carmoisina", AdditiveRiskLevel.HIGH, "Colorante azoico sintético."),
        "E124" to AdditiveSpec("Ponceau 4R", AdditiveRiskLevel.HIGH, "Colorante azoico sintético."),
        "E129" to AdditiveSpec("Rojo Allura AC", AdditiveRiskLevel.HIGH, "Colorante azoico relacionado con sensibilidad infantil."),
        "E131" to AdditiveSpec("Azul patente V", AdditiveRiskLevel.HIGH, "Colorante sintético con potencial alergénico."),
        "E142" to AdditiveSpec("Verde ácido brillante", AdditiveRiskLevel.HIGH, "Colorante sintético controvertido."),
        "E150C" to AdditiveSpec("Caramelo amónico", AdditiveRiskLevel.HIGH, "Puede contener trazas de 4-MEI."),
        "E150D" to AdditiveSpec("Caramelo de sulfito amónico", AdditiveRiskLevel.HIGH, "Colorante de refrescos con posible 4-MEI."),
        "E151" to AdditiveSpec("Negro brillante BN", AdditiveRiskLevel.HIGH, "Colorante azoico sintético."),
        "E154" to AdditiveSpec("Marrón FK", AdditiveRiskLevel.HIGH, "Colorante sintético restringido."),
        "E155" to AdditiveSpec("Marrón HT", AdditiveRiskLevel.HIGH, "Colorante azoico sintético."),
        "E171" to AdditiveSpec("Dióxido de titanio", AdditiveRiskLevel.HIGH, "Prohibido en la UE como aditivo alimentario."),
        "E249" to AdditiveSpec("Nitrito potásico", AdditiveRiskLevel.HIGH, "Conservante cárnico precursor de nitrosaminas."),
        "E250" to AdditiveSpec("Nitrito sódico", AdditiveRiskLevel.HIGH, "Conservante en cárnicos; precursor de nitrosaminas."),
        "E251" to AdditiveSpec("Nitrato sódico", AdditiveRiskLevel.HIGH, "Conservante cárnico transformable en nitrito."),
        "E252" to AdditiveSpec("Nitrato potásico", AdditiveRiskLevel.HIGH, "Conservante transformable en nitritos."),
        "E284" to AdditiveSpec("Ácido bórico", AdditiveRiskLevel.HIGH, "Conservante restringido por toxicidad acumulativa."),
        "E285" to AdditiveSpec("Tetraborato sódico", AdditiveRiskLevel.HIGH, "Conservante restringido."),
        "E320" to AdditiveSpec("Butilhidroxianisol (BHA)", AdditiveRiskLevel.HIGH, "Antioxidante sintético bajo sospecha disruptora."),
        "E321" to AdditiveSpec("Butilhidroxitolueno (BHT)", AdditiveRiskLevel.HIGH, "Antioxidante sintético controvertido."),
        "E924" to AdditiveSpec("Bromato potásico", AdditiveRiskLevel.HIGH, "Mejorante harinero prohibido en la UE."),
        "E951" to AdditiveSpec("Aspartamo", AdditiveRiskLevel.HIGH, "Edulcorante intenso controvertido."),
        "E952" to AdditiveSpec("Ácido ciclámico / Ciclamato", AdditiveRiskLevel.HIGH, "Edulcorante artificial con dudas toxicológicas."),
        "E954" to AdditiveSpec("Sacarina", AdditiveRiskLevel.HIGH, "Edulcorante artificial antiguo."),

        // Riesgo moderado
        "E120" to AdditiveSpec("Ácido carmínico / Cochinilla", AdditiveRiskLevel.MODERATE, "Colorante natural que puede causar alergias."),
        "E132" to AdditiveSpec("Indigotina", AdditiveRiskLevel.MODERATE, "Colorante sintético azul."),
        "E133" to AdditiveSpec("Azul brillante FCF", AdditiveRiskLevel.MODERATE, "Colorante sintético poco recomendable en uso frecuente."),
        "E200" to AdditiveSpec("Ácido sórbico", AdditiveRiskLevel.MODERATE, "Conservante antifúngico habitual."),
        "E202" to AdditiveSpec("Sorbato potásico", AdditiveRiskLevel.MODERATE, "Conservante frecuente en salsas y masas."),
        "E203" to AdditiveSpec("Sorbato cálcico", AdditiveRiskLevel.MODERATE, "Conservante alimentario."),
        "E210" to AdditiveSpec("Ácido benzoico", AdditiveRiskLevel.MODERATE, "Conservante potencialmente irritante."),
        "E211" to AdditiveSpec("Benzoato sódico", AdditiveRiskLevel.MODERATE, "Conservante frecuente en bebidas y salsas."),
        "E212" to AdditiveSpec("Benzoato potásico", AdditiveRiskLevel.MODERATE, "Conservante sintético."),
        "E220" to AdditiveSpec("Dióxido de azufre", AdditiveRiskLevel.MODERATE, "Sulfito; alérgeno y destructor de vitamina B1."),
        "E221" to AdditiveSpec("Sulfito sódico", AdditiveRiskLevel.MODERATE, "Sulfito conservante; posible reacción en asmáticos."),
        "E223" to AdditiveSpec("Metabisulfito sódico", AdditiveRiskLevel.MODERATE, "Sulfito alergénico frecuente."),
        "E224" to AdditiveSpec("Metabisulfito potásico", AdditiveRiskLevel.MODERATE, "Sulfito conservante."),
        "E280" to AdditiveSpec("Ácido propiónico", AdditiveRiskLevel.MODERATE, "Conservante de panadería industrial."),
        "E281" to AdditiveSpec("Propionato sódico", AdditiveRiskLevel.MODERATE, "Conservante en pan de molde."),
        "E282" to AdditiveSpec("Propionato cálcico", AdditiveRiskLevel.MODERATE, "Conservante antimoho en panificación."),
        "E316" to AdditiveSpec("Eritorbato sódico", AdditiveRiskLevel.MODERATE, "Antioxidante frecuente en cárnicos procesados."),
        "E338" to AdditiveSpec("Ácido fosfórico", AdditiveRiskLevel.MODERATE, "Acidulante de refrescos; exceso perjudica absorción mineral."),
        "E339" to AdditiveSpec("Fosfatos sódicos", AdditiveRiskLevel.MODERATE, "Exceso de fosfatos inorgánicos conviene moderarlo."),
        "E340" to AdditiveSpec("Fosfatos potásicos", AdditiveRiskLevel.MODERATE, "Fosfato añadido; moderar consumo frecuente."),
        "E341" to AdditiveSpec("Fosfatos cálcicos", AdditiveRiskLevel.MODERATE, "Regulador de acidez y gasificante."),
        "E407" to AdditiveSpec("Carragenano", AdditiveRiskLevel.MODERATE, "Espesante que puede irritar mucosa intestinal sensible."),
        "E432" to AdditiveSpec("Polisorbato 20", AdditiveRiskLevel.MODERATE, "Emulsionante sintético."),
        "E433" to AdditiveSpec("Polisorbato 80", AdditiveRiskLevel.MODERATE, "Emulsionante asociado a alteración de microbiota."),
        "E435" to AdditiveSpec("Polisorbato 60", AdditiveRiskLevel.MODERATE, "Emulsionante sintético."),
        "E450" to AdditiveSpec("Difosfatos", AdditiveRiskLevel.MODERATE, "Fosfatos añadidos muy frecuentes en ultraprocesados."),
        "E451" to AdditiveSpec("Trifosfatos", AdditiveRiskLevel.MODERATE, "Estabilizante fosfatado en cárnicos y masas."),
        "E452" to AdditiveSpec("Polifosfatos", AdditiveRiskLevel.MODERATE, "Retienen agua en fiambres; moderar fosfatos."),
        "E466" to AdditiveSpec("Carboximetilcelulosa", AdditiveRiskLevel.MODERATE, "Espesante sintético; moderar en consumo diario."),
        "E471" to AdditiveSpec("Mono y diglicéridos de ácidos grasos", AdditiveRiskLevel.MODERATE, "Emulsionante industrial de origen graso."),
        "E472" to AdditiveSpec("Ésteres de mono y diglicéridos", AdditiveRiskLevel.MODERATE, "Emulsionante de bollería y panes industriales."),
        "E476" to AdditiveSpec("Polirricinoleato de poliglicerol", AdditiveRiskLevel.MODERATE, "Emulsionante habitual en coberturas de cacao."),
        "E541" to AdditiveSpec("Fosfato ácido de aluminio y sodio", AdditiveRiskLevel.MODERATE, "Gasificante con contenido de aluminio."),
        "E621" to AdditiveSpec("Glutamato monosódico (GMS)", AdditiveRiskLevel.MODERATE, "Potenciador de sabor de ultraprocesados."),
        "E627" to AdditiveSpec("Guanilato disódico", AdditiveRiskLevel.MODERATE, "Potenciador de sabor asociado a snacks."),
        "E631" to AdditiveSpec("Inosinato disódico", AdditiveRiskLevel.MODERATE, "Potenciador de sabor frecuente en caldos."),
        "E635" to AdditiveSpec("Ribonucleótidos disódicos", AdditiveRiskLevel.MODERATE, "Potenciador de sabor industrial."),
        "E950" to AdditiveSpec("Acesulfamo K", AdditiveRiskLevel.MODERATE, "Edulcorante intenso sintético."),
        "E955" to AdditiveSpec("Sucralosa", AdditiveRiskLevel.MODERATE, "Edulcorante artificial clorado."),

        // Riesgo bajo
        "E14XX" to AdditiveSpec("Almidones modificados", AdditiveRiskLevel.LOW, "Espesante industrial habitual, bien tolerado."),
        "E1412" to AdditiveSpec("Fosfato de dialmidón", AdditiveRiskLevel.LOW, "Almidón modificado espesante."),
        "E1414" to AdditiveSpec("Fosfato de dialmidón acetilado", AdditiveRiskLevel.LOW, "Almidón modificado espesante."),
        "E1422" to AdditiveSpec("Adipato de dialmidón acetilado", AdditiveRiskLevel.LOW, "Almidón modificado en salsas."),
        "E1442" to AdditiveSpec("Fosfato de hidroxipropil dialmidón", AdditiveRiskLevel.LOW, "Almidón modificado espesante."),
        "E150A" to AdditiveSpec("Caramelo natural", AdditiveRiskLevel.LOW, "Caramelo sencillo obtenido calentando azúcares."),
        "E262" to AdditiveSpec("Acetatos de sodio", AdditiveRiskLevel.LOW, "Corrector de acidez seguro."),
        "E270" to AdditiveSpec("Ácido láctico", AdditiveRiskLevel.LOW, "Acidulante natural de fermentación."),
        "E296" to AdditiveSpec("Ácido málico", AdditiveRiskLevel.LOW, "Acidulante presente de forma natural en fruta."),
        "E331" to AdditiveSpec("Citratos de sodio", AdditiveRiskLevel.LOW, "Regulador de acidez derivado del ácido cítrico."),
        "E334" to AdditiveSpec("Ácido tartárico", AdditiveRiskLevel.LOW, "Acidulante natural de la uva."),
        "E401" to AdditiveSpec("Alginato sódico", AdditiveRiskLevel.LOW, "Espesante extraído de algas."),
        "E412" to AdditiveSpec("Goma guar", AdditiveRiskLevel.LOW, "Fibra espesante vegetal."),
        "E415" to AdditiveSpec("Goma xantana", AdditiveRiskLevel.LOW, "Espesante de fermentación seguro."),
        "E420" to AdditiveSpec("Sorbitol", AdditiveRiskLevel.LOW, "Polialcohol edulcorante; exceso puede ser laxante."),
        "E422" to AdditiveSpec("Glicerol", AdditiveRiskLevel.LOW, "Humectante seguro en dosis alimentarias."),
        "E440" to AdditiveSpec("Pectinas", AdditiveRiskLevel.LOW, "Fibra gelificante natural de frutas."),
        "E500" to AdditiveSpec("Carbonatos de sodio", AdditiveRiskLevel.LOW, "Bicarbonato sódico gasificante."),
        "E501" to AdditiveSpec("Carbonatos de potasio", AdditiveRiskLevel.LOW, "Regulador mineral seguro."),
        "E503" to AdditiveSpec("Carbonatos de amonio", AdditiveRiskLevel.LOW, "Gasificante de horneado."),
        "E965" to AdditiveSpec("Maltitol", AdditiveRiskLevel.LOW, "Polialcohol bajo en calorías; moderar en digestión sensible."),
        "E967" to AdditiveSpec("Xilitol", AdditiveRiskLevel.LOW, "Polialcohol de origen vegetal."),

        // Sin riesgo (verdes)
        "E100" to AdditiveSpec("Curcumina", AdditiveRiskLevel.SAFE, "Colorante natural de la cúrcuma."),
        "E140" to AdditiveSpec("Clorofilas", AdditiveRiskLevel.SAFE, "Pigmento verde natural de plantas."),
        "E160A" to AdditiveSpec("Carotenos", AdditiveRiskLevel.SAFE, "Colorante natural precursor de vitamina A."),
        "E160C" to AdditiveSpec("Extracto de pimentón", AdditiveRiskLevel.SAFE, "Colorante natural vegetal."),
        "E162" to AdditiveSpec("Rojo de remolacha", AdditiveRiskLevel.SAFE, "Colorante natural de remolacha."),
        "E170" to AdditiveSpec("Carbonato cálcico", AdditiveRiskLevel.SAFE, "Sal mineral de calcio."),
        "E260" to AdditiveSpec("Ácido acético", AdditiveRiskLevel.SAFE, "Componente natural del vinagre."),
        "E290" to AdditiveSpec("Dióxido de carbono", AdditiveRiskLevel.SAFE, "Gas carbónico inocuo en bebidas."),
        "E300" to AdditiveSpec("Ácido ascórbico (Vitamina C)", AdditiveRiskLevel.SAFE, "Antioxidante natural beneficioso."),
        "E301" to AdditiveSpec("Ascorbato sódico", AdditiveRiskLevel.SAFE, "Sal de vitamina C antioxidante."),
        "E306" to AdditiveSpec("Extracto rico en tocoferoles (Vitamina E)", AdditiveRiskLevel.SAFE, "Antioxidante natural."),
        "E322" to AdditiveSpec("Lecitinas", AdditiveRiskLevel.SAFE, "Emulsionante natural (soja o girasol)."),
        "E330" to AdditiveSpec("Ácido cítrico", AdditiveRiskLevel.SAFE, "Acidulante natural presente en cítricos."),
        "E392" to AdditiveSpec("Extractos de romero", AdditiveRiskLevel.SAFE, "Antioxidante natural herbal."),
        "E406" to AdditiveSpec("Agar-agar", AdditiveRiskLevel.SAFE, "Gelificante natural de algas."),
        "E410" to AdditiveSpec("Goma garrofín", AdditiveRiskLevel.SAFE, "Espesante vegetal de algarroba."),
        "E414" to AdditiveSpec("Goma arábiga", AdditiveRiskLevel.SAFE, "Fibra vegetal natural."),
        "E504" to AdditiveSpec("Carbonatos de magnesio", AdditiveRiskLevel.SAFE, "Antiaglomerante mineral seguro."),
        "E901" to AdditiveSpec("Cera de abejas", AdditiveRiskLevel.SAFE, "Agente de recubrimiento natural.")
    )

    fun normalizeCode(rawTag: String): String {
        val cleaned = rawTag.trim()
            .substringAfter(':')
            .uppercase()
            .replace(" ", "")
        if (cleaned.isBlank()) return ""
        if (specs.containsKey(cleaned)) return cleaned
        // Colapsa sub-variantes romanas (e450i -> E450, e331iii -> E331) pero conserva A/B/C/D en E150A/E150C/E150D
        val noRoman = cleaned.replace(Regex("""^(E\d{3,4})(?:I{1,3}|IV|V|VI)$"""), "$1")
        if (specs.containsKey(noRoman)) return noRoman
        val e150Check = cleaned.replace(Regex("""^(E150[A-D]).*$"""), "$1")
        if (specs.containsKey(e150Check)) return e150Check
        return noRoman
    }

    fun resolveTags(tags: List<String>): List<AdditiveFinding> {
        if (tags.isEmpty()) return emptyList()
        val seen = linkedMapOf<String, AdditiveFinding>()
        for (raw in tags) {
            val code = normalizeCode(raw)
            if (code.isBlank() || seen.containsKey(code)) continue
            val spec = specs[code]
            val finding = if (spec != null) {
                AdditiveFinding(
                    code = code,
                    nameEs = spec.nameEs,
                    risk = spec.risk,
                    noteEs = spec.noteEs
                )
            } else {
                AdditiveFinding(
                    code = code,
                    nameEs = "Aditivo $code",
                    risk = AdditiveRiskLevel.LOW,
                    noteEs = "Aditivo tecnológico autorizado en la UE."
                )
            }
            seen[code] = finding
        }
        return seen.values.sortedByDescending { it.risk.ordinal }
    }
}
