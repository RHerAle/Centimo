# Configuración de Google Drive para Céntimo

Céntimo ofrece **tres formas** de guardar tus facturas y tu Excel en tu Google Drive personal:

---

## Opción 1 (Recomendada): Puente rápido con Apps Script (60 segundos, sin Google Cloud Console)
No requiere crear proyecto en Google Cloud ni registrar huellas SHA-1 ni usuarios de prueba. Todo corre dentro de tu propia cuenta de Google:

1. En **Céntimo → IA y Drive → Puente rápido**, pulsa **Copiar script** (ya incluye tu clave personal aleatoria) y después **Apps Script** para abrir [script.google.com](https://script.google.com/).
2. Pulsa **Nuevo proyecto**, borra el código de ejemplo, pega el script (referencia en [docs/CentimoDriveBridge.gs](docs/CentimoDriveBridge.gs)) y guarda (`Ctrl+S`).
3. Pulsa **Implementar → Nueva implementación**:
   - Tipo: **Aplicación web**
   - Ejecutar como: **Yo**
   - Quién tiene acceso: **Cualquier usuario** *(el acceso sigue protegido por tu `SECRET_TOKEN` personal)*
   - Acepta los permisos de Google Drive la primera vez y copia la **URL de la aplicación web** (`/exec`).
4. Pega la URL en **Céntimo** y pulsa **Probar y sincronizar con Drive**.

Se crearán automáticamente las carpetas `Centimo/` y `Centimo/Fotos_Facturas/` y se actualizará `Centimo_Gastos.xlsx`.

---

## Opción 2: Exportación manual instantánea (Día 1)
Desde **IA y Drive** o **Resumen**:
- **Guardar .xlsx** → elige **Google Drive** en el selector del sistema Android.
- **Backup completo (.zip fotos + Excel)** → exporta el Excel junto con todas las fotos en un único `.zip`.

---

## Opción 3: OAuth nativo con Google Cloud Console (Avanzado)
Si prefieres el inicio de sesión nativo de Google Play Services (`https://www.googleapis.com/auth/drive.file`):

1. Entra en [Google Cloud Console](https://console.cloud.google.com/) y crea un proyecto.
2. En **APIs y servicios → Biblioteca**, habilita **Google Drive API**.
3. En **APIs y servicios → Pantalla de consentimiento de OAuth**:
   - Tipo: **Externo** (en modo *Pruebas*) y añade tu Gmail en **Usuarios de prueba**.
   - Añade el ámbito `https://www.googleapis.com/auth/drive.file`.
4. En **Credenciales → Crear credenciales → ID de cliente de OAuth**:
   - Tipo: **Android**
   - Paquete: `com.rherale.centimo`
   - Huella **SHA-1** del APK Release oficial (también puedes copiarla desde **IA y Drive → OAuth Cloud**):
     ```text
     39:F3:46:20:D0:2C:5A:3B:77:0E:F6:7F:DA:F4:96:31:28:85:68:DA
     ```
5. En **Céntimo → IA y Drive → OAuth Cloud**, pulsa **Conectar con cuenta Google (OAuth)**.

> **Privacidad:** Tus fotos, modelos de IA y tickets se procesan 100% en local en tu móvil. Google Drive solo recibe las fotos y el Excel cuando tú pulsas sincronizar.
