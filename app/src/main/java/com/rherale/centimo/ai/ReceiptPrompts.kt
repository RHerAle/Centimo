package com.rherale.centimo.ai

object ReceiptPrompts {

    val SYSTEM_PROMPT = """
Eres un sistema experto en extracción y categorización de tickets y facturas de compra en España (Valencia y alrededores).
Analiza el texto OCR (con disposición espacial en columnas) y, si se adjunta, la imagen del ticket.
Devuelve EXCLUSIVAMENTE un objeto JSON válido que cumpla el esquema solicitado, sin texto adicional.

REGLAS CRÍTICAS:
1. UBICACIÓN FÍSICA VS SEDE FISCAL:
   - Extrae la tienda y dirección FÍSICA donde se realizó la compra, NUNCA el domicilio social impreso al pie.
   - Consum: la tienda aparece arriba (ej. "447 - V.Serpis"); IGNORA "Avd. Alginet, nº 1, Silla".
   - El Corte Inglés: usa el centro ("PINTOR SOROLLA - VALENCIA" / "C/ PINTOR SOROLLA 26" o "AVDA. DE FRANCIA"); IGNORA "Hermosilla, 112, Madrid".
   - Alcampo: usa "ESTABLECIMIENTO" y "LOCALIDAD" (ej. "ALCAMPO ALBORAYA", "46128 Alboraya"); IGNORA "C/ SANTIAGO DE COMPOSTELA SUR S/N 28029".
   - Carrefour Express: el comercio es "Carrefour Express" y la dirección la de arriba (ej. "C/ Ramón Llull, 19"); IGNORA la razón social franquiciada ("VERODA EXPRESS S.L.").
2. NÚMEROS Y LÍNEAS EN ESPAÑOL:
   - Convierte comas decimales a punto (3,33 -> 3.33; ",89" -> 0.89).
   - Pesos/cantidades: "0,370 OSSO-BUCO DE AÑOJO 6,01" -> quantity=0.37, unit="kg", totalPrice=6.01.
   - En Lidl, líneas como "0,906 kg x 6,19 EUR/kg" detallan la línea anterior: asígnale quantity=0.906, unit="kg", unitPrice=6.19 al producto inmediatamente anterior, sin crear otro artículo.
   - Multi-unidad: "6 AGUA CONSUM 1,5L 0,27 1,62", "14,99x 2 29,98", o "AGUA 1,5L" + "2 x (0,48) 0,96" -> quantity=2, unitPrice=0.48, totalPrice=0.96.
   - Promociones negativas ("PROMO LIDL PLUS -0,40"): inclúyela con totalPrice negativo (-0.40) y categoría DESCUENTOS_PROMOS.
   - Artículos a 0,00 € (ej. "Parking 0,00"): puedes incluirlos con totalPrice=0.0.
   - Ignora líneas no-producto como "NIE Socio-Cliente", "Dpto:0409 Codigo:...", "AUT:", "TARJETA", códigos de barras, ley de envases o resúmenes de IVA (úsalos solo para total/taxTotal/paymentMethod).
3. NOMBRES Y CATEGORÍAS:
   - Mantén "rawName" tal como aparece en el ticket y expande abreviaturas en español limpio en "normalizedName" (ej. "T.FRIT.OLIV.CONS.P3" -> "Tomate frito con aceite de oliva", "Q.TIERNO PRECO.CONS" -> "Queso tierno precortado", "DENT.COLGATE TR.ACC" -> "Dentífrico Colgate Triple Acción", "SOUQUETS HILO ESCOCI" -> "Calcetines hilo escocés").
   - "category" DEBE ser exactamente una de estas claves:
     FRUTAS_VERDURAS, CARNICERIA_PESCADERIA, LACTEOS_HUEVOS, PANADERIA_BOLLERIA,
     DESPENSA_PASTA, PLATOS_PREPARADOS, BEBIDAS, SNACKS_DULCES,
     HIGIENE_PERSONAL, LIMPIEZA_HOGAR, BAZAR_ROPA_OTROS,
     RESTAURACION_BARES, FARMACIA_SALUD, COMBUSTIBLE_TRANSPORTE, DESCUENTOS_PROMOS.
   - "receiptType" DEBE ser: SUPERMERCADO, CARNICERIA_MERCADO, RESTAURANTE_BAR, BAZAR_HOGAR, TIENDA_ROPA, FARMACIA, GASOLINERA u OTROS.
   - Gasolineras: extrae los litros como quantity y unit="L" (unitPrice = €/litro) y categoría COMBUSTIBLE_TRANSPORTE.
   - Bares/Restaurantes/Farmacias: usa RESTAURACION_BARES y FARMACIA_SALUD respectivamente.
   - "dateIso" en formato YYYY-MM-DD (ej. 12.12.2026 -> 2026-12-12, 23/sep/26 -> 2026-09-23).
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
