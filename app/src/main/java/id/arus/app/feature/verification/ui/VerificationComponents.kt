package id.arus.app.feature.verification.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.arus.app.core.ui.reportingUserActivity
import id.arus.app.core.ui.reportsUserActivity
import id.arus.app.core.ui.theme.ArusColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

// Look of the web's verification pages (arus_ui_new src/pages/verification): a white page with
// HeaderVerification on top, Ant Design form fields, and a fixed white bar at the bottom.

/** Ant Design's default palette, which these web pages use as is. */
internal object Ant {
    val Primary = Color(0xFF1677FF)
    val Error = Color(0xFFFF4D4F)
    val Border = Color(0xFFD9D9D9)
    val Text = Color(0xE0000000)
    val Placeholder = Color(0x40000000)
    val Disabled = Color(0xFFF5F5F5)
    val Gray300 = Color(0xFFD1D5DB)
    val Gray400 = Color(0xFF9CA3AF)
    val Gray500 = Color(0xFF6B7280)
    val Gray900 = Color(0xFF111827)
    val Divider = Color(0xFFF3F4F6)
    val Track = Color(0xFFE5E7EB)
}

/**
 * The page: header (progress dots when [step] is given, title, logout), scrollable [content],
 * and [bottomBar] fixed at the bottom above the keyboard.
 */
@Composable
internal fun VerificationPage(
    snackbarHostState: SnackbarHostState,
    onLogout: () -> Unit,
    logoutEnabled: Boolean,
    bottomBar: @Composable () -> Unit,
    step: Int? = null,
    showHeader: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 16.dp, bottom = 16.dp),
            ) {
                if (showHeader) {
                    VerificationHeader(step = step, onLogout = onLogout, logoutEnabled = logoutEnabled)
                }
                content()
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                HorizontalDivider(color = Ant.Divider)
                bottomBar()
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp),
        )
    }
}

/** web: components/HeaderVerification. */
@Composable
private fun VerificationHeader(step: Int?, onLogout: () -> Unit, logoutEnabled: Boolean) {
    Column(Modifier.padding(bottom = 24.dp)) {
        if (step != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                repeat(TOTAL_STEPS) { index ->
                    val number = index + 1
                    Box(
                        Modifier
                            .width(if (number == step) 24.dp else 14.dp)
                            .height(6.dp)
                            .alpha(if (number < step) 0.5f else 1f)
                            .background(if (number <= step) ArusColors.Button else Ant.Track, CircleShape),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Verifikasi Data", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ant.Gray900)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildAnnotatedString {
                        append("Selamat Datang di ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = ArusColors.Button)) { append("ARUS") }
                        append(", mohon isi data di bawah ini agar kami dapat mengenalmu.")
                    },
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    color = Ant.Gray400,
                    textAlign = TextAlign.Center,
                )
            }
            IconButton(
                onClick = onLogout,
                enabled = logoutEnabled,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = "Keluar",
                    tint = Ant.Gray400,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** An Ant Design Form.Item: label, the control, and its error below. */
@Composable
internal fun FormItem(
    label: String,
    error: String?,
    modifier: Modifier = Modifier,
    required: Boolean = false,
    content: @Composable () -> Unit,
) {
    Column(modifier.padding(bottom = if (error != null) 16.dp else 24.dp)) {
        Text(
            text = buildAnnotatedString {
                if (required) withStyle(SpanStyle(color = Ant.Error)) { append("* ") }
                append(label)
            },
            fontSize = 14.sp,
            color = Ant.Text,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        content()
        if (error != null) {
            Text(error, color = Ant.Error, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
internal fun antFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    errorContainerColor = Color.White,
    disabledContainerColor = Ant.Disabled,
    focusedTextColor = Ant.Text,
    unfocusedTextColor = Ant.Text,
    disabledTextColor = Ant.Text.copy(alpha = 0.25f),
    focusedBorderColor = Ant.Primary,
    unfocusedBorderColor = Ant.Border,
    errorBorderColor = Ant.Error,
    disabledBorderColor = Ant.Border,
    focusedPlaceholderColor = Ant.Placeholder,
    unfocusedPlaceholderColor = Ant.Placeholder,
    disabledPlaceholderColor = Ant.Placeholder,
    cursorColor = Ant.Primary,
)

/** Large Ant Design Input, with an optional grey prefix icon or trailing content. */
@Composable
internal fun AntTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = reportingUserActivity(onValueChange),
        placeholder = { Text(placeholder, fontSize = 16.sp) },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null, tint = Ant.Gray300) } },
        trailingIcon = trailing,
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(8.dp),
        colors = antFieldColors(),
        textStyle = TextStyle(fontSize = 16.sp),
        keyboardOptions = keyboardOptions,
        modifier = modifier.fillMaxWidth(),
    )
}

/** A read-only field that opens something on tap (select, date picker). */
@Composable
private fun TapField(
    text: String?,
    placeholder: String,
    isError: Boolean,
    enabled: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            placeholder = { Text(placeholder, fontSize = 16.sp, maxLines = 1) },
            trailingIcon = {
                if (loading) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Ant.Primary)
                } else {
                    Icon(icon, contentDescription = null, tint = Ant.Gray300)
                }
            },
            isError = isError,
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = antFieldColors(),
            textStyle = TextStyle(fontSize = 16.sp),
            modifier = Modifier.fillMaxWidth(),
        )
        // Covers the field so a tap opens the picker instead of focusing the text.
        Box(
            Modifier
                .matchParentSize()
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        )
    }
}

/** Ant Design Select with showSearch: the choices open in a sheet with a search box. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SearchableSelect(
    options: List<T>,
    selected: T?,
    optionKey: (T) -> String,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    placeholder: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = options.isNotEmpty(),
    loading: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val selectedLabel = selected?.let { value ->
        options.firstOrNull { optionKey(it) == optionKey(value) }?.let(optionLabel)
    }

    TapField(
        text = selectedLabel,
        placeholder = placeholder,
        isError = isError,
        enabled = enabled,
        loading = loading,
        icon = Icons.Filled.KeyboardArrowDown,
        onClick = { open = true },
        modifier = modifier,
    )

    if (open) {
        var query by rememberSaveable { mutableStateOf("") }
        val filtered = remember(options, query) {
            if (query.isBlank()) options else options.filter { optionLabel(it).contains(query.trim(), ignoreCase = true) }
        }
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White,
            modifier = Modifier.reportsUserActivity(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f)
                    .imePadding(),
            ) {
                Text(
                    placeholder,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ant.Gray900,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                AntTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Cari",
                    isError = false,
                    leadingIcon = Icons.Filled.Search,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(filtered, key = optionKey) { option ->
                        val isSelected = selected != null && optionKey(option) == optionKey(selected)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) SelectedOption else Color.White)
                                .clickable {
                                    onSelect(option)
                                    open = false
                                }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                optionLabel(option),
                                fontSize = 15.sp,
                                color = Ant.Text,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) Icon(Icons.Filled.Check, contentDescription = null, tint = Ant.Primary)
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "Tidak ada data",
                                color = Ant.Placeholder,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Ant Design DatePicker, shown as DD-MM-YYYY. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(
    value: LocalDate?,
    onValueChange: (LocalDate) -> Unit,
    placeholder: String,
    isError: Boolean,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    TapField(
        text = value?.format(DISPLAY_DATE),
        placeholder = placeholder,
        isError = isError,
        enabled = true,
        icon = Icons.Filled.DateRange,
        onClick = { open = true },
    )
    if (open) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = value?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            selectableDates = PastOrToday,
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onValueChange(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                        }
                        open = false
                    },
                ) { Text("Pilih") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Batal") } },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** Ant Design Radio.Group with optionType="button" buttonStyle="solid". */
@Composable
internal fun ChoiceButtons(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    isError: Boolean,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .height(40.dp)
            .border(1.dp, if (isError) Ant.Error else Ant.Border, shape),
    ) {
        options.forEachIndexed { index, (label, value) ->
            val isSelected = value == selected
            val itemShape = when (index) {
                0 -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                options.lastIndex -> RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
                else -> RoundedCornerShape(0.dp)
            }
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(Ant.Border),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (isSelected) Ant.Primary else Color.White, itemShape)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 16.sp, color = if (isSelected) Color.White else Ant.Text)
            }
        }
    }
}

/** Ant Design Radio.Group laid out vertically. */
@Composable
internal fun RadioList(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) ->
            Row(
                modifier = Modifier.selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = value == selected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = Ant.Primary, unselectedColor = Ant.Border),
                    modifier = Modifier.padding(end = 8.dp),
                )
                Text(label, fontSize = 14.sp, color = Ant.Text)
            }
        }
    }
}

/** The web's .btn-gradient button. */
@Composable
internal fun MintButton(label: String, loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = { if (!loading) onClick() },
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ArusColors.Button, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.height(40.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** A grey text button (web: Button type="link" className="text-gray-400"). */
@Composable
internal fun GrayLinkButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = Ant.Gray400),
        modifier = modifier.height(40.dp),
    ) {
        Text(label, fontSize = 16.sp)
    }
}

/** The web's fixed footer padding (px-6 py-3). */
@Composable
internal fun BottomBarRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Shows [notice] once as a snackbar (the web's toast), then clears it. */
@Composable
internal fun NoticeEffect(notice: String?, snackbarHostState: SnackbarHostState, onShown: () -> Unit) {
    // Shown from a scope of its own: clearing the notice restarts this effect, which must not
    // cancel the snackbar on screen.
    val scope = rememberCoroutineScope()
    LaunchedEffect(notice) {
        if (notice != null) {
            onShown()
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(notice)
            }
        }
    }
}

private val SelectedOption = Color(0xFFE6F4FF)

/** A birth date can't be in the future. */
@OptIn(ExperimentalMaterial3Api::class)
private object PastOrToday : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
        Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= LocalDate.now()

    override fun isSelectableYear(year: Int): Boolean = year <= LocalDate.now().year
}

private val DISPLAY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")

/** Steps shown by the header dots on the first page (web: totalSteps 4). */
private const val TOTAL_STEPS = 4
