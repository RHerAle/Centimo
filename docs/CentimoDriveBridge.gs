// Copia este código completo en https://script.google.com/ (Nuevo proyecto)
// Sustituye TU_CLAVE_SECRETA por la clave personal mostrada dentro de Céntimo (o cópialo directo desde la app).
// Después pulsa Implementar -> Nueva implementación -> Tipo: Aplicación web
// Ejecutar como: Yo | Quién tiene acceso: Cualquier usuario -> Copiar URL /exec en Céntimo.

const SECRET_TOKEN = "TU_CLAVE_SECRETA";

function doPost(e) {
  try {
    const payload = JSON.parse(e.postData.contents);
    if (payload.token !== SECRET_TOKEN) {
      return jsonOut({ ok: false, error: "Clave incorrecta" });
    }

    const rootFolder = getOrCreateFolder(DriveApp.getRootFolder(), "Centimo");
    const photosFolder = getOrCreateFolder(rootFolder, "Fotos_Facturas");

    if (payload.action === "ping") {
      return jsonOut({ ok: true, folderName: rootFolder.getName() });
    }

    if (payload.action === "upload_photo") {
      const existing = photosFolder.getFilesByName(payload.fileName);
      if (existing.hasNext()) {
        const f = existing.next();
        return jsonOut({ ok: true, fileId: f.getId(), webViewLink: f.getUrl() });
      }
      const bytes = Utilities.base64Decode(payload.base64);
      const blob = Utilities.newBlob(bytes, "image/jpeg", payload.fileName);
      const created = photosFolder.createFile(blob);
      return jsonOut({ ok: true, fileId: created.getId(), webViewLink: created.getUrl() });
    }

    if (payload.action === "upload_excel") {
      const oldFiles = rootFolder.getFilesByName(payload.fileName);
      while (oldFiles.hasNext()) {
        oldFiles.next().setTrashed(true);
      }
      const bytes = Utilities.base64Decode(payload.base64);
      const mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
      const blob = Utilities.newBlob(bytes, mime, payload.fileName);
      const created = rootFolder.createFile(blob);
      return jsonOut({ ok: true, fileId: created.getId(), webViewLink: created.getUrl() });
    }

    return jsonOut({ ok: false, error: "Accion no soportada" });
  } catch (err) {
    return jsonOut({ ok: false, error: String(err) });
  }
}

function getOrCreateFolder(parent, name) {
  const it = parent.getFoldersByName(name);
  return it.hasNext() ? it.next() : parent.createFolder(name);
}

function jsonOut(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
