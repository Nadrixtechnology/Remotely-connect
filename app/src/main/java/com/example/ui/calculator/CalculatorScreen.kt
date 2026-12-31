package com.example.ui.calculator

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CalcBg
import com.example.ui.theme.CalcKeyDigit
import com.example.ui.theme.CalcKeyDigitPressed
import com.example.ui.theme.CalcKeyUtility
import com.example.ui.theme.CalcOperatorAmber
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SurfaceLow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorScreen(
    pinMatcher: (String) -> Boolean,
    onSecretUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = remember { CalculatorEngine(pinMatcher) }
    var uiState by remember { mutableStateOf(engine.state) }
    var showHistory by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    fun sync() {
        uiState = engine.state
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CalcBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Subtle top utility strip (History & Backspace)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { showHistory = true },
                    modifier = Modifier.testTag("calc_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.cd_history),
                        tint = InkSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressBackspace()
                        sync()
                    },
                    modifier = Modifier.testTag("calc_backspace_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = stringResource(R.string.cd_backspace),
                        tint = InkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Expression & Result Display
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = uiState.expression,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 18.sp,
                    color = InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                val fontSize = when {
                    uiState.display.length > 11 -> 38.sp
                    uiState.display.length > 8 -> 48.sp
                    else -> 64.sp
                }
                Text(
                    text = uiState.display,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.1f,
                    color = if (uiState.isError) CalcOperatorAmber else InkPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calc_display")
                )
            }

            HorizontalDivider(
                color = SubtleDivider,
                thickness = 1.dp,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // Tactile Keypad Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CalcKey("AC", CalcKeyUtility, InkPrimary, Modifier.weight(1f), "calc_key_ac") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.clearAll(); sync()
                    }
                    CalcKey("±", CalcKeyUtility, InkPrimary, Modifier.weight(1f), "calc_key_sign") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressToggleSign(); sync()
                    }
                    CalcKey("%", CalcKeyUtility, InkPrimary, Modifier.weight(1f), "calc_key_percent") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressPercent(); sync()
                    }
                    CalcKey("÷", CalcOperatorAmber, CalcBg, Modifier.weight(1f), "calc_key_div") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressOperator("÷"); sync()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CalcKey("7", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_7") {
                        engine.pressDigit("7"); sync()
                    }
                    CalcKey("8", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_8") {
                        engine.pressDigit("8"); sync()
                    }
                    CalcKey("9", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_9") {
                        engine.pressDigit("9"); sync()
                    }
                    CalcKey("×", CalcOperatorAmber, CalcBg, Modifier.weight(1f), "calc_key_mul") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressOperator("×"); sync()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CalcKey("4", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_4") {
                        engine.pressDigit("4"); sync()
                    }
                    CalcKey("5", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_5") {
                        engine.pressDigit("5"); sync()
                    }
                    CalcKey("6", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_6") {
                        engine.pressDigit("6"); sync()
                    }
                    CalcKey("−", CalcOperatorAmber, CalcBg, Modifier.weight(1f), "calc_key_sub") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressOperator("−"); sync()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CalcKey("1", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_1") {
                        engine.pressDigit("1"); sync()
                    }
                    CalcKey("2", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_2") {
                        engine.pressDigit("2"); sync()
                    }
                    CalcKey("3", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_3") {
                        engine.pressDigit("3"); sync()
                    }
                    CalcKey("+", CalcOperatorAmber, CalcBg, Modifier.weight(1f), "calc_key_add") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        engine.pressOperator("+"); sync()
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CalcKey(
                        label = "0",
                        backgroundColor = CalcKeyDigit,
                        contentColor = InkPrimary,
                        modifier = Modifier.weight(2f),
                        testTag = "calc_key_0",
                        isWide = true
                    ) {
                        engine.pressDigit("0"); sync()
                    }
                    CalcKey(".", CalcKeyDigit, InkPrimary, Modifier.weight(1f), "calc_key_dot") {
                        engine.pressDecimal(); sync()
                    }
                    CalcKey("=", CalcOperatorAmber, CalcBg, Modifier.weight(1f), "calc_key_eq") {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val unlocked = engine.pressEquals()
                        sync()
                        if (unlocked) {
                            onSecretUnlock()
                        }
                    }
                }
            }
        }
    }

    if (showHistory) {
        ModalBottomSheet(
            onDismissRequest = { showHistory = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceLow,
            contentColor = InkPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.calc_history_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (uiState.history.isNotEmpty()) {
                        TextButton(onClick = {
                            engine.clearHistory()
                            sync()
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(stringResource(R.string.calc_clear_history))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (uiState.history.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.calc_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(uiState.history) { entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CalcKeyDigit)
                                    .clickable {
                                        engine.recallHistoryEntry(entry)
                                        sync()
                                        showHistory = false
                                    }
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = entry.expression,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 13.sp,
                                    color = InkMuted
                                )
                                Text(
                                    text = "= ${entry.result}",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = InkPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcKey(
    label: String,
    backgroundColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    isWide: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animatedBg by animateColorAsState(
        targetValue = when {
            !pressed -> backgroundColor
            backgroundColor == CalcKeyDigit -> CalcKeyDigitPressed
            else -> backgroundColor.copy(alpha = 0.82f)
        },
        animationSpec = spring(stiffness = 700f),
        label = "key_bg"
    )

    Box(
        modifier = modifier
            .height(74.dp)
            .clip(if (isWide) RoundedCornerShape(37.dp) else CircleShape)
            .background(animatedBg)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = InkPrimary.copy(alpha = 0.2f)),
                onClick = onClick
            )
            .testTag(testTag)
            .padding(horizontal = if (isWide) 28.dp else 0.dp),
        contentAlignment = if (isWide) Alignment.CenterStart else Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (label in listOf("÷", "×", "−", "+", "=")) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = if (label == "AC") 22.sp else 28.sp,
            color = contentColor
        )
    }
}
