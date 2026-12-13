# Céntimo

**Céntimo** es una aplicación Android nativa (Kotlin + Jetpack Compose Material 3) para escanear, analizar, categorizar y exportar tus tickets y facturas de compra en España directamente desde el móvil, usando modelos de IA ejecutados 100% en local y sincronización con Google Drive y Excel (`.xlsx`).

## Capturas de pantalla

| Resumen mensual | Lista de facturas | Detalle y categorías | Nutrición y dieta | IA local y OTA GitHub |
| :---: | :---: | :---: | :---: | :---: |
| ![Resumen](docs/screenshots/dashboard.png) | ![Facturas](docs/screenshots/facturas.png) | ![Detalle](docs/screenshots/detalle.png) | ![Nutrición](docs/screenshots/nutricion.png) | ![IA y OTA](docs/screenshots/ia_ota.png) |

## Características principales

- **Pipeline híbrido en 3 capas (100% on-device):**
  1. **OCR espacial de alta resolución** (`ML Kit` + `SpatialReceiptLayoutReconstructor`): conserva la alineación horizontal de artículos (izquierda) e importes (derecha) en tickets largos y arrugados.
  2. **IA multimodal y de texto en local con LiteRT-LM (`0.20.1`)**: descarga directa y reanudable desde Hugging Face (recomendado **Gemma 4 E4B Multimodal** en dispositivos de 16 GB RAM, además de **Qwen 3.5 4B**, **Gemma 4 E2B** y **Qwen 3.5 2B VL**). En modo *Híbrido Inteligente*, si la suma de artículos no cuadra con el total del ticket, escala automáticamente a Visión + OCR.
  3. **Respaldo determinista + aprendizaje personal**: parser especializado en formatos españoles (Consum, Mercadona, Carrefour/Express, Lidl, Alcampo, Carnes Varea, El Corte Inglés) y reglas aprendidas cuando corriges una categoría.
- **Ubicación física vs sede fiscal:** distingue la tienda física real donde compraste (p. ej. `Consum 447 - V.Serpis`, `Alcampo Alboraya`, `El Corte Inglés Pintor Sorolla`) ignorando sedes sociales al pie como Silla o Madrid.
- **Importación múltiple y por `.zip`:** escáner de documentos con cámara, galería múltiple o importación de archivos `.zip` completos omitiendo duplicados por SHA-256.
- **Exportación Excel `.xlsx` multi-hoja nativa:** libro con 5 hojas (`Resumen` con fórmulas `SUMIF`/`COUNTIF`, `Facturas`, `Detalle_Productos`, `Ubicaciones` y `Nutricion_Cesta`).
- **Nutrición tipo Yuka y análisis de dieta (Open Food Facts + IA Local):** evalúa alimentos en 0–100 (Nutri-Score, grupo NOVA 1–4 y riesgo de aditivos E-xxx), incluye catálogo offline de frescos españoles, escáner de código de barras EAN, alternativas más saludables en España, mapa de 10 grupos alimentarios con alertas de posibles carencias y guía dietética opcional con tu modelo Gemma/Qwen local.
- **Google Drive multiusuario o personal:** sincronización con tu cuenta Google mediante OAuth `drive.file` (por defecto, con selector de cuenta y renovación automática si caduca la sesión), **Puente personal (Google Apps Script)** opcional, o exportación instantánea `.xlsx`/`.zip`. Consulta [GOOGLE_DRIVE_SETUP.md](GOOGLE_DRIVE_SETUP.md).
- **Privacidad verificable:** procesamiento 100 % local en el dispositivo, sin servidores externos ni analíticas. Consulta [PRIVACY.md](PRIVACY.md) o la [web oficial de Céntimo](https://rherale.github.io/Centimo/).
- **Actualizaciones OTA vía GitHub Releases:** comprueba automáticamente nuevas versiones en `RHerAle/Centimo`, descarga el `.apk` oficial por HTTPS y lanza el instalador de Android desde la app.

## Instalación

1. Descarga el último archivo `Centimo-v*.apk` desde la sección [Releases](https://github.com/RHerAle/Centimo/releases).
2. Ábrelo en tu móvil Android (API 26+) y acepta instalar aplicaciones de fuentes conocidas cuando el sistema lo solicite.
3. Las futuras actualizaciones llegarán automáticamente dentro de la app (o desde **IA y Drive → Buscar actualización**).

## Compilación desde código fuente

```bash
# Requiere JDK 17 y Android SDK (compileSdk 36)
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```
