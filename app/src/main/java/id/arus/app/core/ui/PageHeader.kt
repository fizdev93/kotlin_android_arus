package id.arus.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.arus.app.core.ui.theme.ArusColors

/** web: MainLayout's global header (h-14; #184c4a with white text, or white with a back chevron). */
@Composable
fun PageHeader(title: String, dark: Boolean, onBack: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (dark) Modifier else Modifier.shadow(2.dp))
            .background(if (dark) ArusColors.DarkGreen else Color.White),
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = if (onBack != null) 8.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Kembali",
                        tint = if (dark) Color.White else HeaderIconGray,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                title,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (dark) Color.White else HeaderTextGray,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            // Keeps the title in the middle of the screen when there is a back button.
            if (onBack != null) Spacer(Modifier.width(48.dp))
        }
    }
}

private val HeaderIconGray = Color(0xFF374151)
private val HeaderTextGray = Color(0xFF111827)
