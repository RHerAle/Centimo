# Céntimo

**Céntimo** es una aplicación Android nativa (Kotlin + Jetpack Compose Material 3) para escanear, analizar, categorizar y exportar tus tickets y facturas de compra en España directamente desde el móvil, usando modelos de IA ejecutados 100% en local y sincronización con Google Drive y Excel (`.xlsx`).

## Capturas de pantalla

| Resumen mensual | Comparador e inflación | Dividir cuenta | Lista inteligente | Nutrición y dieta |
| :---: | :---: | :---: | :---: | :---: |
| ![Resumen](docs/screenshots/dashboard.png) | ![Precios](docs/screenshots/precios.png) | ![Detalle](docs/screenshots/detalle.png) | ![Lista](docs/screenshots/lista.png) | ![Nutrición](docs/screenshots/nutricion.png) |

## Características principales

- **Pipeline híbrido en 3 capas (100% on-device):**
  1. **OCR espacial de alta resolución** (`ML Kit` + `SpatialReceiptLayoutReconstructor`): conserva la alineación horizontal de artículos (izquierda) e importes (derecha) en tickets largos y arrugados.
  2. **IA multimodal y de texto en local con LiteRT-LM (`0.20.1`)**: descarga directa y reanudable desde Hugging Face (recomendado **Gemma 4 E4B Multimodal** en dispositivos de 16 GB RAM, además de **Qwen 3.5 4B**, **Gemma 4 E2B** y **Qwen 3.5 2B VL**). En modo *Híbrido Inteligente*, si la suma de artículos no cuadra con el total del ticket, escala automáticamente a Visión + OCR.
  3. **Respaldo determinista + aprendizaje personal:** parser especializado en formatos españoles (Consum, Mercadona, Carrefour/Express, Lidl, Alcampo, Carnes Varea, El Corte Inglés, gasolineras con litros `€/L`, bares/restaurantes y farmacias) y reglas aprendidas cuando corriges una categoría.
- **Comparador de precios e inflación personal:** calcula el precio unitario comparable (`€/kg`, `€/L`, `€/ud`), dibuja su evolución histórica, detecta el súper más barato y estima el ahorro potencial.
- **Presupuestos mensuales y proyección lineal:** configura un límite global o por categoría/tipo y visualiza en tiempo real la proyección de cierre de mes (`En ritmo` / `Ajustado` / `Superado`).
- **Dividir cuentas de bares y grupos (Bizum):** reparte tickets equitativamente o por plato/línea compartida con ajuste exacto al céntimo y copia/envío directo por WhatsApp.
- **Lista de la compra inteligente:** combina reposición predictiva según tu cadencia real de compra con recomendaciones automáticas para cubrir carencias nutricionales de los últimos 30 días.
- **Ubicación física y mapa interactivo:** distingue la tienda física real frente a la sede fiscal al pie y las sitúa en un mapa interactivo OpenStreetMap (sin acceder a tu GPS).
- **Importación múltiple, PDFs, `.zip`, Compartir Android y Widget:** escáner con cámara, galería, `.zip`, tickets digitales en **PDF** (vía selector o menú *Compartir* de Android) y widget de pantalla de inicio con gasto del mes y escaneo directo.
- **Exportación Excel `.xlsx` Pro con 6 hojas:** `Resumen` (KPIs financieros + nutricionales + fórmulas dinámicas por mes/comercio), `Facturas` (columna `Mes` y enlaces `=HYPERLINK(...)` a Drive), `Detalle_Productos`, `Ubicaciones`, `Nutricion_Cesta` (semáforo + promedio) y `Comparador_Precios`.
- **Nutrición tipo Yuka y análisis de dieta (Open Food Facts + IA Local):** evalúa alimentos en 0–100 (Nutri-Score, grupo NOVA 1–4 y riesgo de aditivos E-xxx), incluye catálogo offline de frescos españoles, escáner de código de barras EAN, alternativas más saludables en España, mapa de 10 grupos alimentarios con alertas de posibles carencias y guía dietética opcional con tu modelo Gemma/Qwen local.
- **Google Drive bidireccional, fotos en la nube y migración entre móviles:** al cambiar de móvil o sincronizar varios dispositivos, restaura facturas, correcciones manuales, reglas aprendidas, presupuestos, lista inteligente y caché nutricional desde `Centimo_Backup.json` mediante OAuth `drive.file` o **Puente personal (Apps Script)**. Las fotos se mantienen en `Centimo/Fotos_Facturas/` (se consultan bajo demanda sin ocupar memoria local, con opción de liberar las ya subidas), protección anti-sobrescritura y respaldo/restauración offline 1:1 en `.zip`. Además detecta posibles tickets duplicados con confirmación doble antes de contarlos dos veces. Consulta [GOOGLE_DRIVE_SETUP.md](GOOGLE_DRIVE_SETUP.md).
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
