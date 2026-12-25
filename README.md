<div align="center">

<br />

<img src="https://img.shields.io/badge/%C2%A2-C%C3%A9ntimo-D95D39?style=for-the-badge&labelColor=1F1B18" alt="Céntimo" height="44" />

<h1>Céntimo</h1>

<p><strong>Hasta el último céntimo.</strong><br />
Escanea tickets, controla tu inflación, analiza la nutrición de tu cesta y exporta a Excel Pro — <strong>100 % en local en tu Android</strong>, con doble OCR integrado, IA opcional en el móvil y sincronización privada con tu Google Drive.</p>

<p>
  <a href="https://github.com/RHerAle/Centimo/releases/latest">
    <img src="https://img.shields.io/github/v/release/RHerAle/Centimo?color=D95D39&label=Versi%C3%B3n&style=flat-square" alt="Última versión" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-2D6A4F?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose%20M3-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Compose" />
  <img src="https://img.shields.io/badge/OCR-ML%20Kit%20%2B%20PaddleOCR%20v5-1F6FEB?style=flat-square" alt="ML Kit + PaddleOCR v5" />
  <img src="https://img.shields.io/badge/IA%20Local-LiteRT--LM%20%2B%20llama.cpp%20(BitNet%201.58b)-E9A825?style=flat-square" alt="IA Local" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/Licencia-AGPL--3.0-1F6FEB?style=flat-square" alt="AGPL-3.0" />
  </a>
  <a href="PRIVACY.md">
    <img src="https://img.shields.io/badge/Privacidad-Sin%20servidores%20propios-2D6A4F?style=flat-square" alt="Privacidad" />
  </a>
</p>

<p>
  <a href="#instalación-rápida-con-actualizaciones-ota"><strong>Descargar APK</strong></a> ·
  <a href="#capturas-de-pantalla">Capturas</a> ·
  <a href="#cómo-funciona-cascada-ocr--ia-en-4-capas">Cómo funciona</a> ·
  <a href="#todo-lo-que-incluye">Funciones</a> ·
  <a href="#benchmark-ia-y-modelos-locales">Modelos IA</a> ·
  <a href="#excel-pro-xlsx-con-6-hojas">Excel Pro</a> ·
  <a href="https://rherale.github.io/Centimo/">Web oficial</a>
</p>

</div>

---

## ¿Qué problema resuelve Céntimo?

Cuando haces la compra en distintos supermercados, bares, farmacias o gasolineras, los tickets acaban en un cajón y nunca sabes **en qué se va exactamente el dinero**, **dónde está más barato cada producto** ni **qué tal estás comiendo**.

**Céntimo** convierte fotos de tickets, PDFs digitales o archivos `.zip` enteros en datos limpios, estructurados y tuyos al 100 %:
- Funciona **desde el primer segundo sin configurar servidores ni descargar gigabytes**, gracias a su **doble capa OCR integrada** (`ML Kit` + `PaddleOCR v5 Latin ONNX`).
- Opcionalmente añade **IA local** (`Centimo-BitNet-2B v2.0` ternario 1.58-bit en `llama.cpp` ARM64, o `Qwen 3.5` / `Gemma 4` mediante `LiteRT-LM` / `llama.cpp`) con un **Benchmark interno** que mide tu móvil y te recomienda el modelo ideal.
- Guarda tus copias de seguridad, fotos bajo demanda y un **Excel Pro de 6 hojas** directamente en **tu propio Google Drive**.

---

## Capturas de pantalla

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/dashboard.png" alt="Resumen mensual" width="230" /><br />
      <sub><strong>Resumen mensual y presupuestos</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/detalle.png" alt="Detalle de factura" width="230" /><br />
      <sub><strong>Detalle, categorías y diccionario</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/precios.png" alt="Comparador de precios e inflación" width="230" /><br />
      <sub><strong>Comparador de precios e inflación</strong></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/nutricion.png" alt="Nutrición tipo Yuka y dieta" width="230" /><br />
      <sub><strong>Nutrición tipo Yuka y dieta</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/lista.png" alt="Lista inteligente" width="230" /><br />
      <sub><strong>Lista de la compra inteligente</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/ia_ota.png" alt="IA local, Drive y OTA" width="230" /><br />
      <sub><strong>IA local, Google Drive y OTA</strong></sub>
    </td>
  </tr>
</table>

---

## Cómo funciona: cascada OCR + IA en 4 capas

Para evitar esperas eternas en lotes grandes y resolver tickets arrugados o con abreviaturas difíciles, Céntimo analiza cada ticket de lo **más rápido** a lo **más profundo**, deteniéndose en cuanto el importe de los artículos cuadra al céntimo con el total:

```mermaid
flowchart TD
    A["📸 Foto, PDF o lote .zip"] --> B["Capa 1 · ML Kit OCR espacial (~0,2 s)<br/>Reconstrucción de columnas + Parser español"]
    B -->|"¿Cuadra al céntimo?"| OK1["✅ Guardado al instante"]
    B -->|"Descuadre o arrugas"| C["Capa 2 · PaddleOCR v5 Latin ONNX (~0,8 s)<br/>Integrado en el APK + contraste térmico"]
    C -->|"¿Cuadra al céntimo?"| OK2["✅ Guardado sin tocar el LLM"]
    C -->|"Aún hay dudas + modelo descargado"| D["Capa 3 · IA local Texto (llama.cpp / LiteRT-LM)<br/>BitNet 1.58b / Qwen 3.5 / Gemma 4 + IA-GBNF"]
    D -->|"¿Cuadra o modo lote?"| OK3["✅ Ticket estructurado"]
    D -->|"Ticket individual complejo"| E["Capa 4 · IA Multimodal Visión + OCR<br/>Lee imagen + texto a la vez"]
    E --> OK4["✅ Reconciliado y listo"]
```

> **Protección inteligente en lotes (`.zip` / múltiples fotos):**
> - Desactiva la escalada automática a Visión para no bloquear el lote.
> - Si la IA falla o un ticket supera **45 s**, activa un cortocircuito automático y termina el resto del lote en **OCR rápido (~0,3 s/ticket)**.
> - Incluye botones **«Solo OCR rápido»** y **«Cancelar»** en vivo durante la importación.

---

## Todo lo que incluye

### Escaneo, comercios españoles y diccionario personal
- **Múltiples entradas:** escáner de documentos con cámara, selección múltiple de galería, importación masiva en `.zip`, **tickets digitales en PDF** (desde la app o el menú *Compartir* de Android) y **widget de escritorio** con gasto del mes y escaneo en un toque.
- **Formatos españoles reales:** Mercadona, Consum, Carrefour / Express, Lidl, Alcampo, El Corte Inglés, carnicerías/mercados, **bares y restaurantes**, **farmacias** y **gasolineras** (litros y 3 decimales `€/L`).
- **Diccionario español + «Mi diccionario personal»:** reconoce cortes y charcutería española (`Fuet`, `Espetec`, `Pluma`, `Secreto`, `Sobrasada`, `Butifarra`, etc.) y te permite **enseñar abreviaturas propias** (`texto del ticket → nombre bonito + categoría`) desde el detalle de cualquier ticket o desde **IA/Drive → Mi diccionario personal**, con opción de aplicar tus reglas a todas las facturas anteriores.
- **Detección anti-duplicados:** avisa automáticamente si escaneas un ticket repetido (por hash o por comercio + fecha + importe) y exige doble confirmación para no contarlo dos veces.

### Finanzas, inflación, grupos y mapa
- **Comparador de precios e inflación personal:** normaliza a precio comparable (`€/kg`, `€/L`, `€/ud`), muestra la evolución histórica, qué súper te sale más barato y el ahorro potencial.
- **Presupuestos mensuales y proyección lineal:** fija límites globales o por categoría/tipo y ve la proyección de cierre de mes (`En ritmo` / `Ajustado` / `Superado`).
- **Dividir cuentas (Bizum / WhatsApp):** reparte tickets de bares o cenas a partes iguales o marcando artículos compartidos con ajuste exacto al céntimo.
- **Lista de la compra inteligente:** sugiere qué toca reponer según tu cadencia real y qué alimentos te faltan para equilibrar tu dieta de los últimos 30 días.
- **Mapa interactivo de tiendas:** distingue la tienda física real frente a la sede fiscal del pie de ticket y las ubica sobre OpenStreetMap **sin pedir permiso de GPS**.

### Nutrición tipo Yuka y mapa de dieta
- **Evaluación 0–100:** cruza tus alimentos con **Open Food Facts** (enviando solo el nombre genérico o código EAN, nunca el ticket) + un catálogo offline de frescos españoles para calcular nota 0–100, **Nutri-Score**, **NOVA (1–4)** y **aditivos E-xxx**.
- **Escáner de código de barras EAN** y buscador de **alternativas más saludables** disponibles en supermercados de España.
- **Mapa de 10 grupos alimentarios:** detecta posibles carencias en ventanas de 14, 30 o 90 días (excluyendo opcionalmente compras compartidas) y ofrece una **guía dietética generada con tu IA local**.

---

## Benchmark IA y modelos locales

Desde **IA/Drive → Benchmark IA y Recomendador**, Céntimo detecta tu RAM, núcleos CPU, SoC, soporte Vulkan y espacio libre, ejecuta un **benchmark real en tu móvil** (ML Kit en ms, PaddleOCR v5 en ms, CPU e IA activa) y marca con **`★ Recomendado para tu móvil`** la mejor opción:

| Motor / Modelo | Descarga | RAM estimada | Visión | Recomendado para |
| :--- | :---: | :---: | :---: | :--- |
| **Doble OCR integrado** (`ML Kit` + `PaddleOCR v5`) | **0 MB** *(en el APK)* | < 0,2 GB | — | **Todos los móviles** (resuelve ~85–90 % en < 1 s sin descargas) |
| [**Centimo-BitNet-2B v2.0 (Ternario 1.58-bit, GGUF)**](https://huggingface.co/RHerAle/Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0) | **0,82 GB** | ~1,0 GB | No | Móviles de **3–5 GB RAM** (ARMv8.0-A+; categorización 15 clases + filtrado de pies con `IA-GBNF` y kernel `TQ2_0 SMLAL`) |
| **Qwen 3.5 4B (Texto INT4 / GGUF)** | 2,75 GB | ~3,0 GB | No | Extracción JSON rápida en español sobre texto OCR (**6–8+ GB RAM**) |
| **Gemma 4 E2B (Ligero Multimodal)** | 2,59 GB | ~2,6 GB | Sí | Móviles de **6–8 GB RAM** con visión multimodal |
| **Qwen 3.5 2B VL (Visión INT8)** | 3,15 GB | ~3,2 GB | Sí | Alternativa compacta multimodal |
| **Gemma 4 E4B (Multimodal / GGUF)** | 3,66 GB | ~3,5 GB | Sí | Móviles de **12–16 GB RAM** (máxima precisión en tickets complejos) |

> Todos los modelos se descargan directamente desde **Hugging Face** (con reanudación e importación de archivos `.litertlm` / `.gguf` locales) y se ejecutan 100 % offline mediante `llama.cpp` (ARM KleidiAI + `TQ2_0 SMLAL`) y `LiteRT-LM`.

---

## Excel Pro (`.xlsx`) con 6 hojas

Exportable en un toque desde la app o sincronizado automáticamente en tu Google Drive (`Centimo/Centimo_Gastos.xlsx`):

| Hoja | Contenido |
| :--- | :--- |
| **`Resumen`** | KPIs financieros y nutricionales con fórmulas dinámicas `SUMIF` / `COUNTIF` por mes y comercio |
| **`Facturas`** | Historial completo con columna `Mes`, método de pago, ubicación y enlaces `=HYPERLINK(...)` a cada foto en Drive |
| **`Detalle_Productos`** | Cada línea de ticket con nombre limpio, categoría, cantidad, precio unitario saneado y total |
| **`Ubicaciones`** | Tiendas físicas agrupadas por sucursal, dirección y gasto acumulado |
| **`Nutricion_Cesta`** | Puntuación 0–100 con semáforo de color, Nutri-Score, NOVA y aditivos |
| **`Comparador_Precios`** | Evolución de precio comparable (`€/kg`, `€/L`, `€/ud`), variación porcentual y súper más barato |

---

## Google Drive bidireccional, fotos en la nube y privacidad

- **Sin servidores propios ni cuentas intermedias:** la app habla solo con tu Google Drive usando el permiso no sensible `drive.file` (solo accede a su carpeta `Centimo/`) o mediante un **Puente personal de Apps Script** sin Google Cloud Console. Ver guía completa en [GOOGLE_DRIVE_SETUP.md](GOOGLE_DRIVE_SETUP.md).
- **Cambio de móvil sin perder nada:** `Centimo_Backup.json` sincroniza bidireccionalmente facturas, ediciones manuales, **Mi diccionario personal**, presupuestos, lista inteligente y caché nutricional (con *tombstones* para borrados seguros y backup offline 1:1 en `.zip`).
- **Fotos en la nube sin llenar el móvil:** las imágenes se suben a `Centimo/Fotos_Facturas/`, puedes sincronizar **solo datos** en otro teléfono, consultar fotos bajo demanda (*En Drive · Ver foto*) y liberar automáticamente o en un toque las fotos locales ya respaldadas.
- **Privacidad transparente:** consulta [PRIVACY.md](PRIVACY.md) o la [política pública](https://rherale.github.io/Centimo/privacy.html).

---

## Instalación rápida (con actualizaciones OTA)

1. Descarga el último archivo **`Centimo-v*.apk`** desde [**GitHub Releases**](https://github.com/RHerAle/Centimo/releases/latest).
2. Ábrelo en tu Android (`API 26+`, `arm64-v8a`) y permite instalar apps desde tu navegador/gestor de archivos si Android lo solicita.
3. Listo: **PaddleOCR v5 + ML Kit ya vienen integrados**. Las siguientes versiones te avisarán automáticamente dentro de la app (**IA/Drive → Buscar actualización**).

---

## Compilación desde código fuente

Requisitos: **JDK 17** y **Android SDK (`compileSdk = 36`, `minSdk = 26`)**.

```bash
git clone https://github.com/RHerAle/Centimo.git
cd Centimo
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

<details>
<summary><strong>Estructura principal del proyecto y stack técnico</strong></summary>

- **UI:** Jetpack Compose + Material 3 (`ui/screens/`, `ui/components/`, `ui/AppNavHost.kt`, `ui/AppViewModel.kt`)
- **Motor OCR + IA local (`ai/`):**
  - `MlKitOcrEngine.kt` + `SpatialReceiptLayoutReconstructor.kt` (Capa 1)
  - `PaddleOcrEngine.kt` + `assets/paddleocr/{det.onnx,rec_latin.onnx,latin_dict.txt}` con `onnxruntime-android` (Capa 2)
  - `LlamaCppReceiptEngine.kt` + `app/src/main/cpp/centimo_llama_jni.cpp` (motor nativo `llama.cpp` + `IA-GBNF` + `TQ2_0 SMLAL` ARMv8.0-A + KleidiAI)
  - `LiteRtLmReceiptEngine.kt` + `ModelDownloadManager.kt` con `litertlm-android` (Capas 3 y 4)
  - `ReceiptAnalysisCoordinator.kt`, `SpanishDeterministicParser.kt`, `ReceiptJsonParser.kt`, `DeviceAiBenchmark.kt`
- **Persistencia y sincronización (`data/`, `drive/`, `export/`):** SQLite v5 con migraciones automáticas, `BackupMergeEngine`, `ZipBatchImporter`, `PdfTicketRenderer`, `GoogleDriveSyncManager`, `AppsScriptDriveSyncManager`, `ExcelExporter` (OOXML nativo sin Apache POI)
- **Analítica y nutrición (`analytics/`, `nutrition/`):** `PriceIntelligenceEngine`, `BudgetAndHabitAnalyzer`, `BillSplitter`, `SmartShoppingListEngine`, `DuplicateReceiptDetector`, `StoreGeocoder`, `OpenFoodFactsClient`, `HealthScoreCalculator`, `DietAnalyzer`
- **Verificación:** 110 tests unitarios y de migración/UI (`./gradlew testDebugUnitTest`) + Android Lint

</details>

---

## Licencia y contribuciones

Este proyecto se distribuye bajo licencia **GNU Affero General Public License v3.0 ([LICENSE](LICENSE))** (ver avisos de terceros en [NOTICE](NOTICE)). Para colaborar o abrir Pull Requests, consulta [CONTRIBUTING.md](CONTRIBUTING.md).

<details>
<summary><strong>Preguntas frecuentes</strong></summary>

- **¿Tengo que descargar un modelo de 3 GB para usar Céntimo?**  
  No. Desde `v1.4.0` el APK incluye ML Kit + PaddleOCR v5 Latin (ONNX) listos offline. Descargar Gemma 4 o Qwen 3.5 es totalmente opcional.
- **¿Cómo conecto Google Drive?**  
  En **IA/Drive → Cuenta Google**, pulsa **Conectar y sincronizar con Drive** y elige tu cuenta. La app solo pide acceso a los archivos que ella misma crea (`drive.file`). Si compilas tu propio fork con otra firma APK, también dispones del modo avanzado **Puente personal** en [GOOGLE_DRIVE_SETUP.md](GOOGLE_DRIVE_SETUP.md).
- **¿Pierdo mis tickets al actualizar por OTA o cambiar de móvil?**  
  No. Al actualizar por OTA se conservan todos los datos locales (con migración automática de BD), y al cambiar de móvil basta conectar tu Drive o importar un `Backup (.zip)`.

</details>
