# Configuración de Google Drive para Céntimo

Céntimo ofrece **tres formas** de guardar tus facturas y tu Excel en Google Drive:

---

## Opción 1 (Por defecto y multiusuario): Cuenta Google (OAuth `drive.file`)

Con OAuth nativo de Google Play Services, cada persona que instala **Céntimo** inicia sesión con **su propia cuenta de Google** y guarda sus fotos + Excel en **su propia carpeta `Centimo/`**, usando exclusivamente el permiso no sensible `https://www.googleapis.com/auth/drive.file` (la app nunca puede ver el resto de tu Drive).

### Para el desarrollador (`RHerAle`) — Configuración única en Google Cloud Console
1. Entra en [Google Cloud Console](https://console.cloud.google.com/) y crea un proyecto (o usa uno existente).
2. En **APIs y servicios → Biblioteca**, habilita **Google Drive API**.
3. En **Google Auth Platform → Públicos / Pantalla de consentimiento de OAuth**:
   - Tipo de usuario: **Externo**.
   - Añade el ámbito no sensible `https://www.googleapis.com/auth/drive.file`.
   - Enlaces oficiales del proyecto:
     - Web principal: `https://rherale.github.io/Centimo/`
     - Política de privacidad: `https://rherale.github.io/Centimo/privacy.html`
4. En **Credenciales → Crear credenciales → ID de cliente de OAuth**:
   - Tipo: **Android**
   - Paquete: `com.rherale.centimo`
   - Huella **SHA-1** del APK Release oficial (también visible y copiable desde **IA y Drive → Ayuda OAuth / SHA-1**):
     ```text
     39:F3:46:20:D0:2C:5A:3B:77:0E:F6:7F:DA:F4:96:31:28:85:68:DA
     ```
   *(Si algún día publicas también en Google Play con Play App Signing, añade un segundo cliente Android con el SHA-1 de Play).*
5. **Compartir con otras personas:**
   - **Grupo pequeño (hasta 100 amigos/familiares):** déjalo en modo **Pruebas (*Testing*)** y añade sus correos Gmail en **Usuarios de prueba**.
   - **Público general (sin añadir correos):** cambia el estado a **En producción (*In Production*)**. Al usar solo `drive.file` (no sensible), no requiere auditoría de seguridad de pago (CASA); Google solo pide la verificación gratuita de marca si subes logotipo personalizado.

### Para cualquier usuario final en la app
1. Abre **Céntimo → IA y Drive → Cuenta Google**.
2. Pulsa **Conectar con Google Drive** (o **Elegir / cambiar cuenta Google** si tienes varios Gmail en el teléfono).
3. Si la sesión OAuth caduca con el tiempo (`HTTP 401`), la app renueva el token automáticamente y reintenta la subida.

---

## Opción 2: Exportación manual instantánea (Sin configuración)
Desde **IA y Drive** o **Resumen**:
- **Guardar .xlsx** → elige **Google Drive** en el selector del sistema Android.
- **Backup completo (.zip fotos + Excel)** → exporta el Excel junto con todas las fotos en un único `.zip`.

---

## Opción 3: Puente personal con Google Apps Script (Uso individual en 60 segundos)
Útil si quieres sincronizar tu Drive personal **sin crear ningún proyecto en Google Cloud Console**:

1. En **Céntimo → IA y Drive → Puente personal**, pulsa **Copiar script** (ya incluye tu clave aleatoria) y abre [script.google.com](https://script.google.com/).
2. Pulsa **Nuevo proyecto**, pega el script (referencia en [docs/CentimoDriveBridge.gs](docs/CentimoDriveBridge.gs)) y guarda (`Ctrl+S`).
3. Pulsa **Implementar → Nueva implementación**:
   - Tipo: **Aplicación web**
   - Ejecutar como: **Yo**
   - Quién tiene acceso: **Cualquier usuario** *(el acceso sigue protegido por tu `SECRET_TOKEN` personal)*
   - Acepta permisos la primera vez y copia la **URL de la aplicación web** (`/exec`).
4. Pégala en **Céntimo** y pulsa **Probar y sincronizar con Drive**.

> **Seguridad:** No compartas tu URL `/exec` ni tu `SECRET_TOKEN` con otras personas, ya que ese puente escribe directamente en **tu** Google Drive personal.

---

> **Privacidad:** Tus fotos, modelos de IA y tickets se procesan 100 % en local en tu móvil. Consulta la [Política de Privacidad](PRIVACY.md).
