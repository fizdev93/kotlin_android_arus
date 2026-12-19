package id.arus.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.arus.app.core.ui.icons.IconlyIcons
import id.arus.app.core.ui.theme.ArusColors

/** The three tabs of the web's components/BottomNav. */
enum class MainTab(val label: String, val icon: ImageVector) {
    Home("Beranda", IconlyIcons.Home),
    Transactions("Transaksi", IconlyIcons.Paper),
    Profile("Saya", IconlyIcons.Profile),
}

/** Height of the tab row, without the navigation bar inset. */
val BottomNavHeight = 64.dp

/** web: components/BottomNav — teal when active, gray otherwise. */
@Composable
fun BottomNav(selected: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        HorizontalDivider(color = Color(0xFFE5E7EB))
        Row(Modifier.height(BottomNavHeight)) {
            MainTab.entries.forEach { tab ->
                // Every tap is passed on: on a sub-page the selected tab leads back to its root.
                NavTab(tab, selected = tab == selected, onClick = { onSelect(tab) })
            }
        }
    }
}

@Composable
private fun RowScope.NavTab(tab: MainTab, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) ArusColors.Primary else Color(0xFF9CA3AF)
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.padding(top = 4.dp))
    }
}
