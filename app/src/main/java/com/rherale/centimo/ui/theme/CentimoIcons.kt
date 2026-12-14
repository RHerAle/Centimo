package com.rherale.centimo.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

// ponytail: inline only the 37 extended Material icons we actually render instead of
// shipping material-icons-extended (11,123 classes / ~40 MB DEX unminified).
private val iconCache = ConcurrentHashMap<String, ImageVector>()

private fun cached(name: String, vararg paths: String, autoMirror: Boolean = false): ImageVector =
    iconCache.getOrPut(name) {
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror
        ).apply {
            val fill = SolidColor(Color.Black)
            for (d in paths) {
                addPath(pathData = addPathNodes(d), fill = fill)
            }
        }.build()
    }

val Icons.Outlined.AccountBalanceWallet: ImageVector get() = cached("AccountBalanceWallet", "M21,7.28V5c0,-1.1,-0.9,-2,-2,-2H5c-1.11,0,-2,0.9,-2,2v14c0,1.1,0.89,2,2,2h14c1.1,0,2,-0.9,2,-2v-2.28c0.59,-0.35,1,-0.98,1,-1.72V9c0,-0.74,-0.41,-1.37,-1,-1.72ZM20,9v6h-7V9h7ZM5,19V5h14v2h-6c-1.1,0,-2,0.9,-2,2v6c0,1.1,0.9,2,2,2h6v2H5Z", "M16,12m-1.5,0a1.5,1.5,0,1,1,3,0a1.5,1.5,0,1,1,-3,0")
val Icons.Outlined.AutoAwesome: ImageVector get() = cached("AutoAwesome", "M19,9l1.25,-2.75l2.75,-1.25l-2.75,-1.25l-1.25,-2.75l-1.25,2.75l-2.75,1.25l2.75,1.25Z", "M19,15l-1.25,2.75l-2.75,1.25l2.75,1.25l1.25,2.75l1.25,-2.75l2.75,-1.25l-2.75,-1.25Z", "M11.5,9.5L9,4L6.5,9.5L1,12l5.5,2.5L9,20l2.5,-5.5L17,12L11.5,9.5ZM9.99,12.99L9,15.17l-0.99,-2.18L5.83,12l2.18,-0.99L9,8.83l0.99,2.18L12.17,12L9.99,12.99Z")
val Icons.Outlined.Book: ImageVector get() = cached("Book", "M18,2L6,2c-1.1,0,-2,0.9,-2,2v16c0,1.1,0.9,2,2,2h12c1.1,0,2,-0.9,2,-2L20,4c0,-1.1,-0.9,-2,-2,-2ZM9,4h2v5l-1,-0.75L9,9L9,4ZM18,20L6,20L6,4h1v9l3,-2.25L13,13L13,4h5v16Z")
val Icons.Outlined.CameraAlt: ImageVector get() = cached("CameraAlt", "M20,4h-3.17L15,2L9,2L7.17,4L4,4c-1.1,0,-2,0.9,-2,2v12c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2L22,6c0,-1.1,-0.9,-2,-2,-2ZM20,18L4,18L4,6h4.05l1.83,-2h4.24l1.83,2L20,6v12ZM12,7c-2.76,0,-5,2.24,-5,5s2.24,5,5,5s5,-2.24,5,-5s-2.24,-5,-5,-5ZM12,15c-1.65,0,-3,-1.35,-3,-3s1.35,-3,3,-3s3,1.35,3,3s-1.35,3,-3,3Z")
val Icons.Outlined.CloudDone: ImageVector get() = cached("CloudDone", "M19.35,10.04C18.67,6.59,15.64,4,12,4C9.11,4,6.6,5.64,5.35,8.04C2.34,8.36,0,10.91,0,14c0,3.31,2.69,6,6,6h13c2.76,0,5,-2.24,5,-5c0,-2.64,-2.05,-4.78,-4.65,-4.96ZM19,18L6,18c-2.21,0,-4,-1.79,-4,-4c0,-2.05,1.53,-3.76,3.56,-3.97l1.07,-0.11l0.5,-0.95C8.08,7.14,9.94,6,12,6c2.62,0,4.88,1.86,5.39,4.43l0.3,1.5l1.53,0.11c1.56,0.1,2.78,1.41,2.78,2.96c0,1.65,-1.35,3,-3,3ZM10,14.18l-2.09,-2.09L6.5,13.5L10,17l6.01,-6.01l-1.41,-1.41Z")
val Icons.Outlined.CloudOff: ImageVector get() = cached("CloudOff", "M24,15c0,-2.64,-2.05,-4.78,-4.65,-4.96C18.67,6.59,15.64,4,12,4c-1.33,0,-2.57,0.36,-3.65,0.97l1.49,1.49C10.51,6.17,11.23,6,12,6c3.04,0,5.5,2.46,5.5,5.5v0.5H19c1.66,0,3,1.34,3,3c0,0.99,-0.48,1.85,-1.21,2.4l1.41,1.41c1.09,-0.92,1.8,-2.27,1.8,-3.81ZM4.41,3.86L3,5.27l2.77,2.77h-0.42C2.34,8.36,0,10.91,0,14c0,3.31,2.69,6,6,6h11.73l2,2l1.41,-1.41L4.41,3.86ZM6,18c-2.21,0,-4,-1.79,-4,-4s1.79,-4,4,-4h1.73l8,8H6Z")
val Icons.Outlined.CloudSync: ImageVector get() = cached("CloudSync", "M21.5,14.98c-0.02,0,-0.03,0,-0.05,0.01C21.2,13.3,19.76,12,18,12c-1.4,0,-2.6,0.83,-3.16,2.02C13.26,14.1,12,15.4,12,17c0,1.66,1.34,3,3,3l6.5,-0.02c1.38,0,2.5,-1.12,2.5,-2.5S22.88,14.98,21.5,14.98ZM21.51,18L21.51,18L15,18c-0.55,0,-1,-0.45,-1,-1s0.45,-1,1,-1h1.25v-0.25c0,-0.97,0.78,-1.75,1.75,-1.75s1.75,0.78,1.75,1.75V17c0,0,1.75,0,1.76,0c0.28,0,0.5,0.22,0.5,0.5C22,17.77,21.78,18,21.51,18ZM10,4.26v2.09C7.67,7.18,6,9.39,6,12c0,1.77,0.78,3.34,2,4.44V14h2v6H4v-2h2.73C5.06,16.54,4,14.4,4,12C4,8.27,6.55,5.15,10,4.26ZM20,6h-2.73c1.43,1.26,2.41,3.01,2.66,5l-2.02,0C17.68,9.64,16.98,8.45,16,7.56V10h-2V4h6V6Z")
val Icons.Outlined.ContentCopy: ImageVector get() = cached("ContentCopy", "M16,1L4,1c-1.1,0,-2,0.9,-2,2v14h2L4,3h12L16,1ZM19,5L8,5c-1.1,0,-2,0.9,-2,2v14c0,1.1,0.9,2,2,2h11c1.1,0,2,-0.9,2,-2L21,7c0,-1.1,-0.9,-2,-2,-2ZM19,21L8,21L8,7h11v14Z")
val Icons.Outlined.DeleteOutline: ImageVector get() = cached("DeleteOutline", "M6,19c0,1.1,0.9,2,2,2h8c1.1,0,2,-0.9,2,-2L18,7L6,7v12ZM8,9h8v10L8,19L8,9ZM15.5,4l-1,-1h-5l-1,1L5,4v2h14L19,4h-3.5Z")
val Icons.Outlined.DeleteSweep: ImageVector get() = cached("DeleteSweep", "M15,16h4v2h-4ZM15,8h7v2h-7ZM15,12h6v2h-6ZM3,18c0,1.1,0.9,2,2,2h6c1.1,0,2,-0.9,2,-2L13,8L3,8v10ZM5,10h6v8L5,18v-8ZM10,4L6,4L5,5L2,5v2h12L14,5h-3Z")
val Icons.Outlined.DocumentScanner: ImageVector get() = cached("DocumentScanner", "M7,3H4v3H2V1h5V3ZM22,6V1h-5v2h3v3H22ZM7,21H4v-3H2v5h5V21ZM20,18v3h-3v2h5v-5H20ZM17,6H7v12h10V6ZM19,18c0,1.1,-0.9,2,-2,2H7c-1.1,0,-2,-0.9,-2,-2V6c0,-1.1,0.9,-2,2,-2h10c1.1,0,2,0.9,2,2V18ZM15,8H9v2h6V8ZM15,11H9v2h6V11ZM15,14H9v2h6V14Z")
val Icons.Outlined.Download: ImageVector get() = cached("Download", "M19,9h-4L15,3L9,3v6L5,9l7,7l7,-7ZM11,11L11,5h2v6h1.17L12,13.17L9.83,11L11,11ZM5,18h14v2L5,20Z")
val Icons.Outlined.Eco: ImageVector get() = cached("Eco", "M6.05,8.05c-2.73,2.73,-2.73,7.17,0,9.9C7.42,19.32,9.21,20,11,20s3.58,-0.68,4.95,-2.05C19.43,14.47,20,4,20,4S9.53,4.57,6.05,8.05ZM14.54,16.54C13.59,17.48,12.34,18,11,18c-0.89,0,-1.73,-0.25,-2.48,-0.68c0.92,-2.88,2.62,-5.41,4.88,-7.32c-2.63,1.36,-4.84,3.46,-6.37,6c-1.48,-1.96,-1.35,-4.75,0.44,-6.54C9.21,7.72,14.04,6.65,17.8,6.2C17.35,9.96,16.28,14.79,14.54,16.54Z")
val Icons.Outlined.EditNote: ImageVector get() = cached("EditNote", "M3,10h11v2H3V10ZM3,8h11V6H3V8ZM3,16h7v-2H3V16ZM18.01,12.87l0.71,-0.71c0.39,-0.39,1.02,-0.39,1.41,0l0.71,0.71c0.39,0.39,0.39,1.02,0,1.41l-0.71,0.71L18.01,12.87ZM17.3,13.58l-5.3,5.3V21h2.12l5.3,-5.3L17.3,13.58Z")
val Icons.Outlined.ExpandLess: ImageVector get() = cached("ExpandLess", "M12,8l-6,6l1.41,1.41L12,10.83l4.59,4.58L18,14l-6,-6Z")
val Icons.Outlined.ExpandMore: ImageVector get() = cached("ExpandMore", "M16.59,8.59L12,13.17L7.41,8.59L6,10l6,6l6,-6l-1.41,-1.41Z")
val Icons.Outlined.FolderOpen: ImageVector get() = cached("FolderOpen", "M20,6h-8l-2,-2L4,4c-1.1,0,-1.99,0.9,-1.99,2L2,18c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2L22,8c0,-1.1,-0.9,-2,-2,-2ZM20,18L4,18L4,8h16v10Z")
val Icons.Outlined.FolderZip: ImageVector get() = cached("FolderZip", "M20,6h-8l-2,-2H4C2.9,4,2.01,4.9,2.01,6L2,18c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2V8C22,6.9,21.1,6,20,6ZM16,16h2v-2h-2v-2h2v-2h-2V8h4v10h-4V16ZM16,16h-2v2H4V6h5.17l2,2H14v2h2v2h-2v2h2V16Z")
val Icons.Outlined.Group: ImageVector get() = cached("Group", "M9,13.75c-2.34,0,-7,1.17,-7,3.5L2,19h14v-1.75c0,-2.33,-4.66,-3.5,-7,-3.5ZM4.34,17c0.84,-0.58,2.87,-1.25,4.66,-1.25s3.82,0.67,4.66,1.25L4.34,17ZM9,12c1.93,0,3.5,-1.57,3.5,-3.5S10.93,5,9,5S5.5,6.57,5.5,8.5S7.07,12,9,12ZM9,7c0.83,0,1.5,0.67,1.5,1.5S9.83,10,9,10s-1.5,-0.67,-1.5,-1.5S8.17,7,9,7ZM16.04,13.81c1.16,0.84,1.96,1.96,1.96,3.44L18,19h4v-1.75c0,-2.02,-3.5,-3.17,-5.96,-3.44ZM15,12c1.93,0,3.5,-1.57,3.5,-3.5S16.93,5,15,5c-0.54,0,-1.04,0.13,-1.5,0.35c0.63,0.89,1,1.98,1,3.15s-0.37,2.26,-1,3.15c0.46,0.22,0.96,0.35,1.5,0.35Z")
val Icons.Outlined.ImageSearch: ImageVector get() = cached("ImageSearch", "M18,13v7L4,20L4,6h5.02c0.05,-0.71,0.22,-1.38,0.48,-2L4,4c-1.1,0,-2,0.9,-2,2v14c0,1.1,0.9,2,2,2h14c1.1,0,2,-0.9,2,-2v-5l-2,-2ZM16.5,18h-11l2.75,-3.53l1.96,2.36l2.75,-3.54L16.5,18ZM19.3,8.89c0.44,-0.7,0.7,-1.51,0.7,-2.39C20,4.01,17.99,2,15.5,2S11,4.01,11,6.5s2.01,4.5,4.49,4.5c0.88,0,1.7,-0.26,2.39,-0.7L21,13.42L22.42,12L19.3,8.89ZM15.5,9C14.12,9,13,7.88,13,6.5S14.12,4,15.5,4S18,5.12,18,6.5S16.88,9,15.5,9Z")
val Icons.Outlined.Map: ImageVector get() = cached("Map", "M20.5,3l-0.16,0.03L15,5.1L9,3L3.36,4.9c-0.21,0.07,-0.36,0.25,-0.36,0.48L3,20.5c0,0.28,0.22,0.5,0.5,0.5l0.16,-0.03L9,18.9l6,2.1l5.64,-1.9c0.21,-0.07,0.36,-0.25,0.36,-0.48L21,3.5c0,-0.28,-0.22,-0.5,-0.5,-0.5ZM10,5.47l4,1.4v11.66l-4,-1.4L10,5.47ZM5,6.46l3,-1.01v11.7l-3,1.16L5,6.46ZM19,17.54l-3,1.01L16,6.86l3,-1.16v11.84Z")
val Icons.Outlined.OpenInBrowser: ImageVector get() = cached("OpenInBrowser", "M19,4L5,4c-1.11,0,-2,0.9,-2,2v12c0,1.1,0.89,2,2,2h4v-2L5,18L5,8h14v10h-4v2h4c1.1,0,2,-0.9,2,-2L21,6c0,-1.1,-0.89,-2,-2,-2ZM12,10l-4,4h3v6h2v-6h3l-4,-4Z")
val Icons.Outlined.PhotoLibrary: ImageVector get() = cached("PhotoLibrary", "M20,4v12L8,16L8,4h12m0,-2L8,2c-1.1,0,-2,0.9,-2,2v12c0,1.1,0.9,2,2,2h12c1.1,0,2,-0.9,2,-2L22,4c0,-1.1,-0.9,-2,-2,-2ZM11.5,11.67l1.69,2.26l2.48,-3.1L19,15L9,15ZM2,6v14c0,1.1,0.9,2,2,2h14v-2L4,20L4,6L2,6Z")
val Icons.Outlined.PictureAsPdf: ImageVector get() = cached("PictureAsPdf", "M20,2L8,2c-1.1,0,-2,0.9,-2,2v12c0,1.1,0.9,2,2,2h12c1.1,0,2,-0.9,2,-2L22,4c0,-1.1,-0.9,-2,-2,-2ZM20,16L8,16L8,4h12v12ZM4,6L2,6v14c0,1.1,0.9,2,2,2h14v-2L4,20L4,6ZM16,12L16,9c0,-0.55,-0.45,-1,-1,-1h-2v5h2c0.55,0,1,-0.45,1,-1ZM14,9h1v3h-1L14,9ZM18,11h1v-1h-1L18,9h1L19,8h-2v5h1ZM10,11h1c0.55,0,1,-0.45,1,-1L12,9c0,-0.55,-0.45,-1,-1,-1L9,8v5h1v-2ZM10,9h1v1h-1L10,9Z")
val Icons.Outlined.PieChart: ImageVector get() = cached("PieChart", "M12,2C6.48,2,2,6.48,2,12s4.48,10,10,10s10,-4.48,10,-10S17.52,2,12,2ZM19.93,11L13,11L13,4.07c3.61,0.45,6.48,3.32,6.93,6.93ZM4,12c0,-4.07,3.06,-7.44,7,-7.93v15.86c-3.94,-0.49,-7,-3.86,-7,-7.93ZM13,19.93L13,13h6.93c-0.45,3.61,-3.32,6.48,-6.93,6.93Z")
val Icons.Outlined.QrCodeScanner: ImageVector get() = cached("QrCodeScanner", "M9.5,6.5v3h-3v-3H9.5M11,5H5v6h6V5L11,5ZM9.5,14.5v3h-3v-3H9.5M11,13H5v6h6V13L11,13ZM17.5,6.5v3h-3v-3H17.5M19,5h-6v6h6V5L19,5ZM13,13h1.5v1.5H13V13ZM14.5,14.5H16V16h-1.5V14.5ZM16,13h1.5v1.5H16V13ZM13,16h1.5v1.5H13V16ZM14.5,17.5H16V19h-1.5V17.5ZM16,16h1.5v1.5H16V16ZM17.5,14.5H19V16h-1.5V14.5ZM17.5,17.5H19V19h-1.5V17.5ZM22,7h-2V4h-3V2h5V7ZM22,22v-5h-2v3h-3v2H22ZM2,22h5v-2H4v-3H2V22ZM2,2v5h2V4h3V2H2Z")
val Icons.Outlined.SaveAlt: ImageVector get() = cached("SaveAlt", "M19,12v7L5,19v-7L3,12v7c0,1.1,0.9,2,2,2h14c1.1,0,2,-0.9,2,-2v-7h-2ZM13,12.67l2.59,-2.58L17,11.5l-5,5l-5,-5l1.41,-1.41L11,12.67L11,3h2v9.67Z")
val Icons.Outlined.Speed: ImageVector get() = cached("Speed", "M20.38,8.57l-1.23,1.85a8,8,0,0,1,-0.22,7.58H5.07A8,8,0,0,1,15.58,6.85l1.85,-1.23A10,10,0,0,0,3.35,19a2,2,0,0,0,1.72,1h13.85a2,2,0,0,0,1.74,-1a10,10,0,0,0,-0.27,-10.44Z", "M10.59,15.41a2,2,0,0,0,2.83,0l5.66,-8.49l-8.49,5.66a2,2,0,0,0,0,2.83Z")
val Icons.Outlined.SwapHoriz: ImageVector get() = cached("SwapHoriz", "M6.99,11L3,15l3.99,4v-3H14v-2H6.99v-3ZM21,9l-3.99,-4v3H10v2h7.01v3L21,9Z")
val Icons.Outlined.Sync: ImageVector get() = cached("Sync", "M12,4L12,1L8,5l4,4L12,6c3.31,0,6,2.69,6,6c0,1.01,-0.25,1.97,-0.7,2.8l1.46,1.46C19.54,15.03,20,13.57,20,12c0,-4.42,-3.58,-8,-8,-8ZM12,18c-3.31,0,-6,-2.69,-6,-6c0,-1.01,0.25,-1.97,0.7,-2.8L5.24,7.74C4.46,8.97,4,10.43,4,12c0,4.42,3.58,8,8,8v3l4,-4l-4,-4v3Z")
val Icons.Outlined.SystemUpdate: ImageVector get() = cached("SystemUpdate", "M17,1.01L7,1c-1.1,0,-2,0.9,-2,2v18c0,1.1,0.9,2,2,2h10c1.1,0,2,-0.9,2,-2L19,3c0,-1.1,-0.9,-1.99,-2,-1.99ZM17,19L7,19L7,5h10v14ZM16,13h-3L13,8h-2v5L8,13l4,4l4,-4Z")
val Icons.Outlined.TableView: ImageVector get() = cached("TableView", "M19,7H9C7.9,7,7,7.9,7,9v10c0,1.1,0.9,2,2,2h10c1.1,0,2,-0.9,2,-2V9C21,7.9,20.1,7,19,7ZM19,9v2H9V9H19ZM13,15v-2h2v2H13ZM15,17v2h-2v-2H15ZM11,15H9v-2h2V15ZM17,13h2v2h-2V13ZM9,17h2v2H9V17ZM17,19v-2h2v2H17ZM6,17H5c-1.1,0,-2,-0.9,-2,-2V5c0,-1.1,0.9,-2,2,-2h10c1.1,0,2,0.9,2,2v1h-2V5H5v10h1V17Z")
val Icons.Outlined.WarningAmber: ImageVector get() = cached("WarningAmber", "M12,5.99L19.53,19L4.47,19L12,5.99M12,2L1,21h22L12,2ZM13,16h-2v2h2v-2ZM13,10h-2v4h2v-4Z")
val Icons.Outlined.ZoomIn: ImageVector get() = cached("ZoomIn", "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59,16,11.11,16,9.5C16,5.91,13.09,3,9.5,3S3,5.91,3,9.5S5.91,16,9.5,16c1.61,0,3.09,-0.59,4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5ZM9.5,14C7.01,14,5,11.99,5,9.5S7.01,5,9.5,5S14,7.01,14,9.5S11.99,14,9.5,14ZM10,7L9,7v2L7,9v1h2v2h1v-2h2L12,9h-2Z")
val Icons.AutoMirrored.Outlined.ReceiptLong: ImageVector get() = cached("ReceiptLong", "M19.5,3.5L18,2l-1.5,1.5L15,2l-1.5,1.5L12,2l-1.5,1.5L9,2L7.5,3.5L6,2v14H3v3c0,1.66,1.34,3,3,3h12c1.66,0,3,-1.34,3,-3V2L19.5,3.5ZM15,20H6c-0.55,0,-1,-0.45,-1,-1v-1h10V20ZM19,19c0,0.55,-0.45,1,-1,1s-1,-0.45,-1,-1v-3H8V5h11V19Z", "M9,7h6v2h-6Z", "M16,7h2v2h-2Z", "M9,10h6v2h-6Z", "M16,10h2v2h-2Z", autoMirror = true)
val Icons.AutoMirrored.Outlined.TrendingDown: ImageVector get() = cached("TrendingDown", "M16,18l2.29,-2.29l-4.88,-4.88l-4,4L2,7.41L3.41,6l6,6l4,-4l6.3,6.29L22,12v6h-6Z", autoMirror = true)
val Icons.AutoMirrored.Outlined.TrendingUp: ImageVector get() = cached("TrendingUp", "M16,6l2.29,2.29l-4.88,4.88l-4,-4L2,16.59L3.41,18l6,-6l4,4l6.3,-6.29L22,12V6h-6Z", autoMirror = true)
