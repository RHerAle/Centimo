# Configuración de Google Drive para Céntimo

Céntimo ofrece **dos formas** de guardar tus facturas y tu Excel en Google Drive:

## Opción 1: Exportación inmediata sin configuración (Día 1)
Desde la pestaña **IA y Drive** (o **Resumen**) puedes pulsar:
- **Guardar .xlsx** → elige **Google Drive** en el selector del sistema Android para guardar `Centimo_Gastos.xlsx` directamente en tu carpeta de Drive.
- **Compartir Backup Completo (.zip)** → genera un paquete con el Excel y todas las fotos organizadas en `Fotos_Facturas/`.

---

## Opción 2: Sincronización automática con 1 toque (OAuth Google Drive API)
Para que el botón **"Sincronizar ahora"** cree automáticamente las carpetas `Centimo/` y `Fotos_Facturas/` en tu Drive y actualice `Centimo_Gastos.xlsx` sin pasos manuales:

1. Entra en [Google Cloud Console](https://console.cloud.google.com/) y crea un proyecto (por ejemplo `Centimo Personal`).
2. En **APIs y servicios → Biblioteca**, busca **Google Drive API** y pulsa **Habilitar**.
3. En **APIs y servicios → Pantalla de consentimiento de OAuth**:
   - Tipo: **Externo** (en modo *Pruebas*).
   - Añade tu correo personal de Gmail en **Usuarios de prueba**.
   - Añade el ámbito no sensible `https://www.googleapis.com/auth/drive.file` (solo accede a los archivos y carpetas creados por la propia app).
4. En **Credenciales → Crear credenciales → ID de cliente de OAuth**:
   - Tipo de aplicación: **Android**
   - Nombre del paquete: `com.rherale.centimo`
   - Huella digital **SHA-1** del APK Release oficial (`Centimo-v1.0.0.apk`):
     ```text
     39:F3:46:20:D0:2C:5A:3B:77:0E:F6:7F:DA:F4:96:31:28:85:68:DA
     ```
   - *(Opcional, si compilas en modo Debug desde Android Studio)* añade otro cliente Android con la huella SHA-1 de tu debug keystore:
     ```bash
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
     ```
5. Abre **Céntimo → IA y Drive → Conectar y sincronizar con Google Drive** y acepta el permiso en tu Xiaomi 13T Pro.

> **Privacidad:** Tus fotos, modelos de IA y tickets se procesan 100% en local en tu móvil. Google Drive solo recibe las fotos y el Excel cuando tú pulsas sincronizar.
