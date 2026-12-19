package id.arus.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.arus.app.core.ui.theme.ArusColors

/**
 * web: IdleLogoutGuard's "Session Timeout" modal. Dismissing it continues the session, as the
 * modal's onCancel. Shows the real time left (the web's text always says 1 minute).
 */
@Composable
fun IdleWarningDialog(remainingMs: Long, onContinue: () -> Unit, onLogout: () -> Unit) {
    AlertDialog(
        onDismissRequest = onContinue,
        title = { Text("Sesi Akan Berakhir", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Text(
                "Sesi Anda akan berakhir dalam ${formatRemaining(remainingMs)} karena tidak ada aktivitas. " +
                    "Apakah Anda ingin melanjutkan sesi atau keluar sekarang?",
                fontSize = 14.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onContinue) { Text("Lanjutkan Sesi", color = ArusColors.Primary) }
        },
        dismissButton = {
            TextButton(onClick = onLogout) { Text("Keluar", color = ArusColors.Danger) }
        },
        containerColor = Color.White,
    )
}

/** "1:59" for 119 s; a part second counts as a whole one, so 0:00 never shows. */
internal fun formatRemaining(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0) + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
