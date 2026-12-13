# Política de Privacidad de Céntimo

**Última actualización:** diciembre de 2026  
**Desarrollador:** RHerAle ([github.com/RHerAle/Centimo](https://github.com/RHerAle/Centimo))  
**Versión web oficial:** [https://rherale.github.io/Centimo/privacy.html](https://rherale.github.io/Centimo/privacy.html)

**Céntimo** es una aplicación Android gratuita y de código abierto diseñada para digitalizar tickets de compra y controlar gastos personales. Su diseño parte de un principio estricto de privacidad: **tus facturas y tus datos permanecen bajo tu control y no pasan por servidores propios del desarrollador.**

---

## 1. Datos tratados y dónde se almacenan

- **Procesamiento 100 % en local (*on-device*):** El reconocimiento óptico de caracteres (Google ML Kit OCR) y el análisis mediante modelos de lenguaje o visión (Gemma / Qwen ejecutados con LiteRT-LM) se ejecutan íntegramente en la memoria de tu teléfono.
- **Base de datos local:** Los comercios, fechas, productos, importes, categorías, reglas aprendidas y copias de tus fotografías se almacenan únicamente en el almacenamiento privado de la app (`centimo.db` y carpeta interna de imágenes) dentro de tu dispositivo.
- **Cero servidores del desarrollador y cero telemetría:** Céntimo no recopila analíticas de uso, identificadores publicitarios, cookies ni historiales de compra en ningún servidor de RHerAle ni de terceros con fines comerciales.

## 2. Permisos del dispositivo

- **Cámara (`CAMERA`) y selector multimedia:** Se utilizan exclusivamente cuando decides escanear un ticket nuevo o importar imágenes/.zip desde tu móvil. No se accede en segundo plano ni sin tu acción directa.
- **Internet (`INTERNET` / `ACCESS_NETWORK_STATE`):** Se utiliza únicamente para:
  1. Descargar de forma opcional los pesos de modelos de IA abiertos desde **Hugging Face** (`huggingface.co`) si eliges activar un modelo local avanzado.
  2. Comprobar actualizaciones públicas de la aplicación en **GitHub Releases** (`api.github.com/repos/RHerAle/Centimo`).
  3. Sincronizar copias de tus facturas y tu Excel si decides conectar tu **Google Drive** o tu **Puente personal (Google Apps Script)**.
  4. **Consultas nutricionales en Open Food Facts (activado por defecto y desactivable):** Para productos envasados, la app consulta `search.openfoodfacts.org` / `world.openfoodfacts.org` enviando **únicamente** el nombre genérico del producto, la cadena comercial o el código de barras EAN que decidas escanear. **Nunca** se envían fotos de tickets, importes, ubicaciones ni identidad del usuario. Los alimentos frescos se evalúan 100 % sin conexión.
  5. **Mapa interactivo de tiendas (OpenStreetMap / Nominatim, opcional bajo acción del usuario):** Si abres la pestaña **Mapa** o pulsas **Ubicar en mapa**, la app geocodifica únicamente las **direcciones públicas de los comercios** impresas en tus tickets (p. ej. `Consum 447 - V.Serpis, Valencia`) mediante Android `Geocoder` y OpenStreetMap Nominatim (`nominatim.openstreetmap.org`), y descarga los mosaicos del mapa (`tile.openstreetmap.org`). **Nunca** accede al GPS ni envía la ubicación del usuario.
  6. **Compartir PDFs y tickets desde otras apps:** Si envías un PDF (p. ej. ticket digital de supermercado o correo) a Céntimo, Android `PdfRenderer` lo renderiza localmente dentro de tu dispositivo sin enviarlo a la nube.
- **Instalar paquetes (`REQUEST_INSTALL_PACKAGES`, solo edición GitHub):** Se utiliza únicamente cuando confirmas la instalación de una actualización oficial descargada por HTTPS desde los Releases de `RHerAle/Centimo`.

## 3. Uso de los servicios de Google y Google Drive (`drive.file`)

Si decides usar la sincronización con **Google Drive**:

- **Ámbito mínimo (`https://www.googleapis.com/auth/drive.file`):** Céntimo solo solicita permiso de acceso por archivo creado por la propia app. **No puede leer, listar ni modificar otros archivos o carpetas de tu Google Drive.**
- **Datos creados en tu Drive:** Únicamente la carpeta `Centimo/`, las imágenes subidas dentro de `Centimo/Fotos_Facturas/`, tu historial sincronizado en `Centimo_Backup.json` (solo datos estructurados, reglas aprendidas, presupuestos, lista y caché nutricional) y la hoja de cálculo `Centimo_Gastos.xlsx`. Puedes sincronizar solo datos sin descargar ni ocupar almacenamiento local de fotos, y consultar cualquier foto en la nube bajo demanda. Cada usuario sincroniza solo en su propia cuenta de Google.
- **Cumplimiento con la política de datos de usuario de Google APIs:** El uso y la transferencia a cualquier otra aplicación de la información recibida desde las APIs de Google cumple con la [*Google API Services User Data Policy*](https://developers.google.com/terms/api-services-user-data-policy), incluidos los requisitos de **Uso Limitado (*Limited Use*)**. No vendemos, alquilamos ni utilizamos tus datos para publicidad ni entrenamiento de modelos externos.
- **Puente personal opcional (Google Apps Script):** Si utilizas tu propio script desplegado en `script.google.com`, la comunicación ocurre directamente entre tu teléfono y tu propia cuenta de Google protegida por tu `SECRET_TOKEN` personal.

## 4. Retención, revocación y eliminación de datos

- Puedes borrar facturas concretas o desinstalar la aplicación en cualquier momento para eliminar todos los datos locales de tu dispositivo.
- Desde **Céntimo → IA y Drive → Desconectar** puedes cerrar la sesión OAuth y borrar los identificadores vinculados en la app.
- También puedes revocar de forma permanente el acceso de Céntimo a tu cuenta en cualquier momento desde [myaccount.google.com/permissions](https://myaccount.google.com/permissions) y eliminar manualmente la carpeta `Centimo/` de tu Google Drive.

## 5. Contacto

Si tienes dudas sobre privacidad o deseas informar de un problema de seguridad, abre un *issue* en [github.com/RHerAle/Centimo/issues](https://github.com/RHerAle/Centimo/issues) o consulta la ficha pública del desarrollador en GitHub (`@RHerAle`).

---

- **Cero asesoramiento médico:** Los índices nutricionales (0–100 tipo Yuka, Nutri-Score, NOVA y posibles carencias dietéticas) son **meramente informativos y orientativos** en base a los tickets analizados y datos abiertos de Open Food Facts. No sustituyen el criterio de un médico ni de un dietista-nutricionista.
- **English Summary (for Google OAuth & Play Review)**

- **App Name:** Céntimo (`com.rherale.centimo`)
- **Homepage:** [https://rherale.github.io/Centimo/](https://rherale.github.io/Centimo/)
- **Privacy Policy:** [https://rherale.github.io/Centimo/privacy.html](https://rherale.github.io/Centimo/privacy.html)
- **On-device only:** Receipt OCR and local AI categorization/diet coaching run strictly on the user's Android device with no developer backend servers, analytics, or ads.
- **Open Food Facts & OpenStreetMap (optional):** When enabled, Céntimo queries Open Food Facts using only generic food names or scanned EAN barcodes (never receipt photos, totals, or user identity) to compute nutrition and additive insights. If you open the optional store map, only public merchant store addresses from receipts are geocoded via Android Geocoder / OpenStreetMap Nominatim and OSM map tiles are loaded—Céntimo never accesses device GPS or user location. Local PDF imports render strictly on-device. Information is educational only, not medical advice.
- **Google Drive access (`drive.file` non-sensitive scope):** Used solely at the user's explicit request to back up scanned receipt photos (`Centimo/Fotos_Facturas/`), sync structured app state between devices (`Centimo_Backup.json`), and export the user's expense workbook (`Centimo_Gastos.xlsx`) to the user's own Google Drive. Photos remain cloud-first and are only downloaded on demand when viewed.
- **Limited Use:** Céntimo's use of information received from Google APIs adheres strictly to the Google API Services User Data Policy, including the Limited Use requirements. Users can disconnect inside the app or revoke access anytime via Google Account Permissions.
