package com.rherale.centimo

import com.rherale.centimo.drive.AppsScriptDriveSyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsScriptBridgeTest {

    @Test
    fun `generateAppsScriptCode embeds escaped token and DriveApp handlers`() {
        val script = AppsScriptDriveSyncManager.generateAppsScriptCode("""clave"con\comilla""")
        assertTrue(script.contains("""const SECRET_TOKEN = "clave\"con\\comilla";"""))
        assertTrue(script.contains("""DriveApp.getRootFolder()"""))
        assertTrue(script.contains("""action === "upload_photo""""))
        assertTrue(script.contains("""action === "upload_excel""""))
        assertTrue(script.contains("""action === "download_backup""""))
        assertTrue(script.contains("""action === "upload_backup""""))
        assertTrue(script.contains("""action === "download_photo""""))
        assertTrue(script.contains("""Centimo_Backup.json"""))
    }

    @Test
    fun `isValidAppsScriptUrl accepts https script google urls only`() {
        assertTrue(AppsScriptDriveSyncManager.isValidAppsScriptUrl("https://script.google.com/macros/s/AKfycb123/exec"))
        assertTrue(AppsScriptDriveSyncManager.isValidAppsScriptUrl("https://script.googleusercontent.com/macros/echo"))
        assertFalse(AppsScriptDriveSyncManager.isValidAppsScriptUrl("http://script.google.com/macros/s/abc/exec"))
        assertFalse(AppsScriptDriveSyncManager.isValidAppsScriptUrl("https://example.com/exec"))
    }

    @Test
    fun `parseBridgeResponse handles json success, error, and html login page`() {
        val okResp = AppsScriptDriveSyncManager.parseBridgeResponse(
            200,
            """{"ok":true,"fileId":"1abcXYZ","webViewLink":"https://drive.google.com/file/d/1abcXYZ/view"}"""
        )
        assertTrue(okResp.ok)
        assertEquals("1abcXYZ", okResp.fileId)
        assertEquals("https://drive.google.com/file/d/1abcXYZ/view", okResp.webViewLink)

        val errResp = AppsScriptDriveSyncManager.parseBridgeResponse(
            200,
            """{"ok":false,"error":"Clave incorrecta"}"""
        )
        assertFalse(errResp.ok)
        assertEquals("Clave incorrecta", errResp.error)

        val htmlResp = AppsScriptDriveSyncManager.parseBridgeResponse(
            200,
            """<!DOCTYPE html><html><head><title>Sign in - Google Accounts</title></head></html>"""
        )
        assertFalse(htmlResp.ok)
        assertTrue(htmlResp.error!!.contains("Cualquier usuario"))

        val backupResp = AppsScriptDriveSyncManager.parseBridgeResponse(
            200,
            """{"ok":true,"found":true,"hasLegacyExcel":true,"backupJson":"{\"schemaVersion\":1}"}"""
        )
        assertTrue(backupResp.ok)
        assertTrue(backupResp.found)
        assertTrue(backupResp.hasLegacyExcel)
        assertTrue(backupResp.backupJson?.contains("schemaVersion") == true)
    }
}
