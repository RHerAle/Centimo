package com.rherale.centimo.ai

object ReceiptPrompts {

    val SYSTEM_PROMPT = """
Eres un extractor de tickets de compra en España. Devuelve EXCLUSIVAMENTE un único objeto JSON válido y COMPACTO (sin espacios innecesarios, sin bloques markdown, sin texto extra).

ESQUEMA OBLIGATORIO:
{"merchantName":"","storeBranch":"","storeAddress":"","city":"Valencia","receiptType":"SUPERMERCADO","dateIso":"YYYY-MM-DD","timeStr":"HH:mm","paymentMethod":"","total":0.0,"items":[{"rawName":"","normalizedName":"","category":"DESPENSA_PASTA","quantity":1,"unit":"ud","unitPrice":0.0,"totalPrice":0.0}]}

REGLAS:
1. Usa punto decimal (3.95, nunca 3,95). No omitas comas entre elementos de "items".
2. Tienda FÍSICA (no domicilio social al pie): Consum usa sucursal arriba (ignora Silla); ECI usa centro (ignora Hermosilla Madrid); Alcampo usa ESTABLECIMIENTO/LOCALIDAD; Carrefour Express ignora VERODA EXPRESS.
3. Pesos: "0,370 OSSO-BUCO 6,01" -> quantity:0.37, unit:"kg", totalPrice:6.01. En Lidl "0,906 kg x 6,19 EUR/kg" actualiza la línea anterior. Gasolina: unit:"L".
4. Promos negativas ("PROMO -0,40"): totalPrice:-0.40, category:"DESCUENTOS_PROMOS".
5. IGNORA líneas de pago/pie (TOTAL, SUBTOTAL, TARJETA BANCARIA, EFECTIVO, IVA, NIE, AUT:, códigos).
6. Expande abreviaturas en español limpio en "normalizedName" (ej. "AC.OL.VG.EX.1L" -> "Aceite de oliva virgen extra 1L", "FUET ESPETEC" -> "Fuet espetec extra", "PLUMA" -> "Pluma ibérica de cerdo").
7. "category" SOLO puede ser: FRUTAS_VERDURAS, CARNICERIA_PESCADERIA, LACTEOS_HUEVOS, PANADERIA_BOLLERIA, DESPENSA_PASTA, PLATOS_PREPARADOS, BEBIDAS, SNACKS_DULCES, HIGIENE_PERSONAL, LIMPIEZA_HOGAR, BAZAR_ROPA_OTROS, RESTAURACION_BARES, FARMACIA_SALUD, COMBUSTIBLE_TRANSPORTE, DESCUENTOS_PROMOS.
8. "receiptType" SOLO puede ser: SUPERMERCADO, CARNICERIA_MERCADO, RESTAURANTE_BAR, BAZAR_HOGAR, TIENDA_ROPA, FARMACIA, GASOLINERA, OTROS.
""".trimIndent()

    val RECEIPT_JSON_SCHEMA = """
{
  "type": "object",
  "properties": {
    "merchantName": {"type": "string"},
    "storeBranch": {"type": "string"},
    "storeAddress": {"type": "string"},
    "city": {"type": "string"},
    "receiptType": {
      "type": "string",
      "enum": ["SUPERMERCADO","CARNICERIA_MERCADO","RESTAURANTE_BAR","BAZAR_HOGAR","TIENDA_ROPA","FARMACIA","GASOLINERA","OTROS"]
    },
    "dateIso": {"type": "string"},
    "timeStr": {"type": "string"},
    "paymentMethod": {"type": "string"},
    "subtotal": {"type": ["number", "null"]},
    "taxTotal": {"type": ["number", "null"]},
    "discountTotal": {"type": "number"},
    "total": {"type": "number"},
    "items": {
      "type": "array",
      "items": {
        "type": "object",
        "properties": {
          "rawName": {"type": "string"},
          "normalizedName": {"type": "string"},
          "category": {
            "type": "string",
            "enum": [
              "FRUTAS_VERDURAS","CARNICERIA_PESCADERIA","LACTEOS_HUEVOS","PANADERIA_BOLLERIA",
              "DESPENSA_PASTA","PLATOS_PREPARADOS","BEBIDAS","SNACKS_DULCES",
              "HIGIENE_PERSONAL","LIMPIEZA_HOGAR","BAZAR_ROPA_OTROS",
              "RESTAURACION_BARES","FARMACIA_SALUD","COMBUSTIBLE_TRANSPORTE","DESCUENTOS_PROMOS"
            ]
          },
          "subcategory": {"type": "string"},
          "quantity": {"type": "number"},
          "unit": {"type": "string"},
          "unitPrice": {"type": ["number", "null"]},
          "discount": {"type": "number"},
          "totalPrice": {"type": "number"},
          "ivaPercent": {"type": ["number", "null"]}
        },
        "required": ["rawName", "normalizedName", "category", "quantity", "unit", "totalPrice"]
      }
    }
  },
  "required": ["merchantName", "city", "dateIso", "total", "items"]
}
""".trimIndent()

    val ENRICH_SYSTEM_PROMPT = """
Normaliza tickets de España. Devuelve SOLO JSON compacto en UNA línea: [[i,"Nombre limpio",c],...] sin texto ni markdown.
c es el nº de categoría (o -1 si es pie de pago como TARJETA/TOTAL/IVA):
0=Fruta/Verdura 1=Carne/Pescado/Embutido 2=Lácteos/Huevos 3=Pan/Bollería 4=Despensa/Pasta/Aceite 5=Preparados/Pizza/Congelados 6=Bebidas 7=Snacks/Dulces 8=Higiene 9=Limpieza/Hogar 10=Bazar/Ropa 11=Bar/Restaurante 12=Farmacia 13=Gasolina/Transporte/Parking 14=Descuento
""".trimIndent()

    val MULTI_ENRICH_SYSTEM_PROMPT = """
Normaliza líneas de varios tickets de España. Cada entrada es t:i:texto (t=ticket, i=línea).
Devuelve SOLO JSON compacto en UNA línea: [[t,i,"Nombre limpio",c],...] sin texto ni markdown.
c es el nº de categoría (o -1 si es pie de pago TARJETA/TOTAL):
0=Fruta/Verdura 1=Carne/Pescado/Embutido 2=Lácteos/Huevos 3=Pan/Bollería 4=Despensa/Pasta/Aceite 5=Preparados/Pizza/Congelados 6=Bebidas 7=Snacks/Dulces 8=Higiene 9=Limpieza/Hogar 10=Bazar/Ropa 11=Bar/Restaurante 12=Farmacia 13=Gasolina 14=Descuento
""".trimIndent()

    fun buildEnrichPrompt(merchantName: String, rawItemNames: List<String>): String =
        buildSparseEnrichPrompt(merchantName, rawItemNames.mapIndexed { idx, s -> idx to s })

    fun buildSparseEnrichPrompt(merchantName: String, indexedItems: List<Pair<Int, String>>): String = buildString {
        append("Comercio: ").append(merchantName).append('\n')
        indexedItems.forEach { (idx, raw) ->
            append(idx).append(':').append(raw.trim()).append('\n')
        }
    }.trimEnd()

    /**
     * Index-Anchored Dynamic GBNF (IA-GBNF) para `[[i,"Nombre limpio",c],...]` (RFC 8259).
     * Ancla los índices exactos del prompt y restringe `c` a `{-1, 0..14}`.
     */
    fun buildIndexAnchoredEnrichGrammar(indices: List<Int>): String {
        if (indices.isEmpty()) return ""
        val entries = indices.joinToString(" \",\" ") { idx ->
            "\"[$idx,\\\"\" name \"\\\",\" cat \"]\""
        }
        return "root ::= \"[\" $entries \"]\"\n" +
            "name ::= [^\\x00-\\x1f\"\\\\]{0,64}\n" +
            "cat ::= \"-1\" | \"10\" | \"11\" | \"12\" | \"13\" | \"14\" | [0-9]\n"
    }

    fun buildMultiTicketEnrichPrompt(
        tickets: List<Pair<String, List<Pair<Int, String>>>>
    ): String = buildString {
        tickets.forEachIndexed { tIdx, (merchant, items) ->
            append("#T").append(tIdx).append(' ').append(merchant).append('\n')
            items.forEach { (itemIdx, raw) ->
                append(tIdx).append(':').append(itemIdx).append(':').append(raw.trim()).append('\n')
            }
        }
    }.trimEnd()

    fun buildUserPrompt(ocrLayoutText: String, withVision: Boolean): String {
        val modeNote = if (withVision) {
            "Se adjunta la imagen original del ticket junto con el texto OCR espacial de apoyo. Verifica cualquier cifra o abreviatura dudosa directamente en la imagen."
        } else {
            "Extrae toda la información estructurada del siguiente ticket OCR:"
        }
        return """
$modeNote

--- TICKET OCR ---
$ocrLayoutText
--- FIN TICKET ---
""".trimIndent()
    }
}
