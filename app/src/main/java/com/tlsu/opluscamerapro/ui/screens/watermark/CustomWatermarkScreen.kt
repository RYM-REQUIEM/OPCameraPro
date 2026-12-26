package com.tlsu.opluscamerapro.ui.screens.watermark

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tlsu.opluscamerapro.R
import com.tlsu.opluscamerapro.data.CustomWatermarkConfig
import com.tlsu.opluscamerapro.ui.MainViewModel
import com.tlsu.opluscamerapro.ui.components.NoRootAccessDialog
import com.tlsu.opluscamerapro.utils.CustomWatermarkAssetHelper
import com.tlsu.opluscamerapro.utils.CustomWatermarkJsonBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private val TEXT_COLOR_PRESETS = listOf(
    "#FFFFFF",
    "#111111",
    "#FF8933",
    "#F5C76B",
    "#FF6B9D",
    "#5CC8FF"
)

private val FRAME_BG_PRESETS = listOf(
    "#FFFFFF",
    "#0E0E0E",
    "#1E1E1E",
    "#F4EFE6"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomWatermarkScreen(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    coroutineScope: CoroutineScope
) {
    val isLoading = viewModel.isLoading
    val hasRootAccess = viewModel.hasRootAccess
    val appConfig by viewModel.config.collectAsState()
    val wm = appConfig.customWatermark
    val context = LocalContext.current

    var previewLandscape by remember { mutableStateOf(false) }
    var previewLightPhoto by remember { mutableStateOf(false) }
    var deviceMarketName by remember { mutableStateOf(android.os.Build.MODEL) }
    var hasLegacyPack by remember { mutableStateOf(false) }
    var leftBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rightBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var hexDialogTarget by remember { mutableStateOf<String?>(null) } // "title", "subtitle", "frame"
    var hexInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        deviceMarketName = CustomWatermarkAssetHelper.getDeviceMarketNamePreview()
        hasLegacyPack = CustomWatermarkAssetHelper.hasLegacyStickersPack()
    }

    LaunchedEffect(wm.leftImagePath, wm.assetRevision) {
        leftBitmap = CustomWatermarkAssetHelper.loadPreviewBitmap(wm.leftImagePath)
    }

    LaunchedEffect(wm.rightImagePath, wm.assetRevision) {
        rightBitmap = CustomWatermarkAssetHelper.loadPreviewBitmap(wm.rightImagePath)
    }

    val leftImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val rev = System.currentTimeMillis()
                val saved = CustomWatermarkAssetHelper.saveImageFromUri(context, uri, "left", rev)
                if (saved != null) {
                    viewModel.updateCustomWatermark {
                        it.copy(
                            leftImageEnabled = true,
                            leftImagePath = saved.path,
                            leftImageAspect = saved.aspectRatio,
                            assetRevision = rev
                        )
                    }
                    snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_image_saved))
                } else {
                    snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_image_failed))
                }
            }
        }
    }

    val rightImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val rev = System.currentTimeMillis()
                val saved = CustomWatermarkAssetHelper.saveImageFromUri(context, uri, "right", rev)
                if (saved != null) {
                    viewModel.updateCustomWatermark {
                        it.copy(
                            rightImageEnabled = true,
                            rightImagePath = saved.path,
                            rightImageAspect = saved.aspectRatio,
                            assetRevision = rev
                        )
                    }
                    snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_image_saved))
                } else {
                    snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_image_failed))
                }
            }
        }
    }

    if (hexDialogTarget != null) {
        AlertDialog(
            onDismissRequest = { hexDialogTarget = null },
            title = { Text(stringResource(R.string.wm_hex_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.wm_hex_dialog_hint))
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { hexInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("#RRGGBB / #AARRGGBB") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = hexDialogTarget
                    val fallback = when (target) {
                        "frame" -> "#FFFFFF"
                        "subtitle" -> "#E0FFFFFF"
                        else -> "#FFFFFF"
                    }
                    val normalized = CustomWatermarkJsonBuilder.normalizeColorHex(hexInput, fallback)
                    viewModel.updateCustomWatermark { cur ->
                        when (target) {
                            "title" -> cur.copy(titleColor = normalized)
                            "subtitle" -> cur.copy(subtitleColor = normalized)
                            "frame" -> cur.copy(frameBgColor = normalized)
                            else -> cur
                        }
                    }
                    hexDialogTarget = null
                }) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { hexDialogTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (isLoading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.loading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        } else if (!hasRootAccess) {
            NoRootAccessDialog()
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.wm_screen_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 12.dp, start = 4.dp)
                )

                // 1. Живое превью (Портрет 3:4 / Горизонталь 4:3)
                WmSectionCard(title = stringResource(R.string.wm_preview_title)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !previewLandscape,
                            onClick = { previewLandscape = false },
                            label = { Text(stringResource(R.string.wm_preview_portrait)) }
                        )
                        FilterChip(
                            selected = previewLandscape,
                            onClick = { previewLandscape = true },
                            label = { Text(stringResource(R.string.wm_preview_landscape)) }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        FilterChip(
                            selected = previewLightPhoto,
                            onClick = { previewLightPhoto = !previewLightPhoto },
                            label = {
                                Text(
                                    stringResource(
                                        if (previewLightPhoto) R.string.wm_preview_bg_light else R.string.wm_preview_bg_dark
                                    )
                                )
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    WatermarkLivePreview(
                        config = wm,
                        leftBitmap = leftBitmap,
                        rightBitmap = rightBitmap,
                        deviceMarketName = deviceMarketName,
                        landscape = previewLandscape,
                        lightPhoto = previewLightPhoto
                    )
                }

                // 2. Включение, выбор штатного слота и быстрый импорт Lappland
                WmSectionCard(title = stringResource(R.string.wm_section_general)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.wm_enable_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = stringResource(R.string.wm_enable_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = wm.enabled,
                            onCheckedChange = { checked ->
                                viewModel.updateCustomWatermark { it.copy(enabled = checked) }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.wm_slot_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val isFrameMode = wm.layoutMode == "frame"
                    val slotLabels = if (isFrameMode) {
                        listOf(
                            "realme_brand_imprint_inspirationPhoto_1" to stringResource(R.string.wm_slot_flux1),
                            "personalize_masterSign_1" to stringResource(R.string.wm_slot_master_sign),
                            "hassel_style_1" to stringResource(R.string.wm_slot_hassel_frame)
                        )
                    } else {
                        listOf(
                            "text_style_2" to stringResource(R.string.wm_slot_text2),
                            "text_style_1" to stringResource(R.string.wm_slot_text1),
                            "text_style_3" to stringResource(R.string.wm_slot_text3),
                            "hassel_text_style_1" to stringResource(R.string.wm_slot_hassel_text)
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        slotLabels.forEach { (slotId, label) ->
                            FilterChip(
                                selected = wm.targetSlot == slotId,
                                onClick = {
                                    viewModel.updateCustomWatermark { it.copy(targetSlot = slotId) }
                                },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.wm_slot_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hasLegacyPack) {
                        Spacer(modifier = Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = {
                                coroutineScope.launch {
                                    val rev = System.currentTimeMillis()
                                    val (left, right) = CustomWatermarkAssetHelper.importLegacyStickersPack(rev)
                                    if (left != null || right != null) {
                                        viewModel.updateCustomWatermark { cur ->
                                            cur.copy(
                                                enabled = true,
                                                targetSlot = CustomWatermarkJsonBuilder.DEFAULT_OVERLAY_SLOT,
                                                layoutMode = "overlay",
                                                horizontalAlign = "center",
                                                verticalPosition = "bottom",
                                                useDeviceModelName = true,
                                                titleSize = 11f,
                                                titleWeight = 600,
                                                titleColor = "#FFFFFF",
                                                textShadow = true,
                                                leftImageEnabled = left != null,
                                                leftImagePath = left?.path ?: cur.leftImagePath,
                                                leftImageAspect = left?.aspectRatio ?: cur.leftImageAspect,
                                                leftImageHeight = 30f,
                                                leftImageMargin = 6f,
                                                rightImageEnabled = right != null,
                                                rightImagePath = right?.path ?: cur.rightImagePath,
                                                rightImageAspect = right?.aspectRatio ?: cur.rightImageAspect,
                                                rightImageHeight = 28f,
                                                rightImageMargin = 6f,
                                                assetRevision = rev
                                            )
                                        }
                                        snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_legacy_imported))
                                    } else {
                                        snackbarHostState.showSnackbar(context.getString(R.string.wm_toast_image_failed))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.wm_import_legacy_btn))
                        }
                    }
                }

                // 3. Картинка слева от текста
                StickerEditorCard(
                    title = stringResource(R.string.wm_left_image_title),
                    enabled = wm.leftImageEnabled,
                    bitmap = leftBitmap,
                    heightVal = wm.leftImageHeight,
                    marginVal = wm.leftImageMargin,
                    alphaVal = wm.leftImageAlpha,
                    onEnabledChange = { v -> viewModel.updateCustomWatermark { it.copy(leftImageEnabled = v) } },
                    onPickClick = { leftImagePicker.launch("image/*") },
                    onClearClick = {
                        viewModel.updateCustomWatermark {
                            it.copy(leftImageEnabled = false, leftImagePath = "", assetRevision = System.currentTimeMillis())
                        }
                    },
                    onHeightChange = { v -> viewModel.updateCustomWatermark { it.copy(leftImageHeight = v) } },
                    onMarginChange = { v -> viewModel.updateCustomWatermark { it.copy(leftImageMargin = v) } },
                    onAlphaChange = { v -> viewModel.updateCustomWatermark { it.copy(leftImageAlpha = v) } }
                )

                // 4. Картинка справа от текста
                StickerEditorCard(
                    title = stringResource(R.string.wm_right_image_title),
                    enabled = wm.rightImageEnabled,
                    bitmap = rightBitmap,
                    heightVal = wm.rightImageHeight,
                    marginVal = wm.rightImageMargin,
                    alphaVal = wm.rightImageAlpha,
                    onEnabledChange = { v -> viewModel.updateCustomWatermark { it.copy(rightImageEnabled = v) } },
                    onPickClick = { rightImagePicker.launch("image/*") },
                    onClearClick = {
                        viewModel.updateCustomWatermark {
                            it.copy(rightImageEnabled = false, rightImagePath = "", assetRevision = System.currentTimeMillis())
                        }
                    },
                    onHeightChange = { v -> viewModel.updateCustomWatermark { it.copy(rightImageHeight = v) } },
                    onMarginChange = { v -> viewModel.updateCustomWatermark { it.copy(rightImageMargin = v) } },
                    onAlphaChange = { v -> viewModel.updateCustomWatermark { it.copy(rightImageAlpha = v) } }
                )

                // 5. Текст и подзаголовок
                WmSectionCard(title = stringResource(R.string.wm_section_text)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.wm_use_device_name_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = stringResource(R.string.wm_use_device_name_desc, deviceMarketName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = wm.useDeviceModelName,
                            onCheckedChange = { checked ->
                                viewModel.updateCustomWatermark { it.copy(useDeviceModelName = checked) }
                            }
                        )
                    }

                    if (!wm.useDeviceModelName) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = wm.titleText,
                            onValueChange = { txt ->
                                viewModel.updateCustomWatermark { it.copy(titleText = txt) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.wm_custom_title_label)) }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    LabeledSlider(
                        label = stringResource(R.string.wm_title_size_label, wm.titleSize.roundToInt()),
                        value = wm.titleSize,
                        range = 7f..20f,
                        onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(titleSize = v) } }
                    )

                    LabeledSlider(
                        label = stringResource(R.string.wm_title_weight_label, wm.titleWeight),
                        value = wm.titleWeight.toFloat(),
                        range = 400f..800f,
                        steps = 3,
                        onValueChange = { v ->
                            val snapped = ((v / 100f).roundToInt() * 100).coerceIn(400, 800)
                            viewModel.updateCustomWatermark { it.copy(titleWeight = snapped) }
                        }
                    )

                    ColorPresetRow(
                        label = stringResource(R.string.wm_title_color_label, wm.titleColor),
                        selectedHex = wm.titleColor,
                        presets = TEXT_COLOR_PRESETS,
                        onSelect = { hex -> viewModel.updateCustomWatermark { it.copy(titleColor = hex) } },
                        onCustomHexClick = {
                            hexInput = wm.titleColor
                            hexDialogTarget = "title"
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    Text(
                        text = stringResource(R.string.wm_subtitle_mode_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val subModes = listOf(
                        "none" to stringResource(R.string.wm_sub_none),
                        "exif" to stringResource(R.string.wm_sub_exif),
                        "datetime" to stringResource(R.string.wm_sub_datetime),
                        "location" to stringResource(R.string.wm_sub_location),
                        "custom" to stringResource(R.string.wm_sub_custom)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subModes.forEach { (mode, label) ->
                            FilterChip(
                                selected = wm.subtitleMode == mode,
                                onClick = { viewModel.updateCustomWatermark { it.copy(subtitleMode = mode) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    if (wm.subtitleMode == "custom") {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = wm.subtitleText,
                            onValueChange = { txt ->
                                viewModel.updateCustomWatermark { it.copy(subtitleText = txt) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.wm_subtitle_text_label)) }
                        )
                    }

                    if (wm.subtitleMode != "none") {
                        Spacer(modifier = Modifier.height(8.dp))
                        LabeledSlider(
                            label = stringResource(R.string.wm_subtitle_size_label, wm.subtitleSize.roundToInt()),
                            value = wm.subtitleSize,
                            range = 5f..14f,
                            onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(subtitleSize = v) } }
                        )
                        ColorPresetRow(
                            label = stringResource(R.string.wm_subtitle_color_label, wm.subtitleColor),
                            selectedHex = wm.subtitleColor,
                            presets = TEXT_COLOR_PRESETS,
                            onSelect = { hex -> viewModel.updateCustomWatermark { it.copy(subtitleColor = hex) } },
                            onCustomHexClick = {
                                hexInput = wm.subtitleColor
                                hexDialogTarget = "subtitle"
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.wm_text_shadow_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = wm.textShadow,
                            onCheckedChange = { v -> viewModel.updateCustomWatermark { it.copy(textShadow = v) } }
                        )
                    }
                }

                // 6. Расположение и рамка
                WmSectionCard(title = stringResource(R.string.wm_section_layout)) {
                    Text(
                        text = stringResource(R.string.wm_layout_mode_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = wm.layoutMode == "overlay",
                            onClick = {
                                viewModel.updateCustomWatermark {
                                    CustomWatermarkJsonBuilder.sanitizeConfig(
                                        it.copy(
                                            layoutMode = "overlay",
                                            titleColor = if (it.titleColor == "#111111") "#FFFFFF" else it.titleColor
                                        )
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.wm_mode_overlay)) }
                        )
                        FilterChip(
                            selected = wm.layoutMode == "frame",
                            onClick = {
                                viewModel.updateCustomWatermark {
                                    CustomWatermarkJsonBuilder.sanitizeConfig(
                                        it.copy(
                                            layoutMode = "frame",
                                            titleColor = if (it.titleColor == "#FFFFFF" && it.frameBgColor == "#FFFFFF") "#111111" else it.titleColor
                                        )
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.wm_mode_frame)) }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.wm_align_h_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "left" to stringResource(R.string.wm_align_left),
                            "center" to stringResource(R.string.wm_align_center),
                            "right" to stringResource(R.string.wm_align_right)
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = wm.horizontalAlign == id,
                                onClick = { viewModel.updateCustomWatermark { it.copy(horizontalAlign = id) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    if (wm.layoutMode == "overlay") {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.wm_align_v_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = wm.verticalPosition == "bottom",
                                onClick = { viewModel.updateCustomWatermark { it.copy(verticalPosition = "bottom") } },
                                label = { Text(stringResource(R.string.wm_pos_bottom)) }
                            )
                            FilterChip(
                                selected = wm.verticalPosition == "top",
                                onClick = { viewModel.updateCustomWatermark { it.copy(verticalPosition = "top") } },
                                label = { Text(stringResource(R.string.wm_pos_top)) }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        LabeledSlider(
                            label = stringResource(R.string.wm_border_x_label, wm.borderX.roundToInt()),
                            value = wm.borderX,
                            range = 4f..40f,
                            onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(borderX = v) } }
                        )
                        LabeledSlider(
                            label = stringResource(R.string.wm_border_y_label, wm.borderY.roundToInt()),
                            value = wm.borderY,
                            range = 4f..40f,
                            onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(borderY = v) } }
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        LabeledSlider(
                            label = stringResource(R.string.wm_frame_height_label, wm.frameHeight.roundToInt()),
                            value = wm.frameHeight,
                            range = 40f..88f,
                            onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(frameHeight = v) } }
                        )
                        LabeledSlider(
                            label = stringResource(R.string.wm_border_x_label, wm.borderX.roundToInt()),
                            value = wm.borderX,
                            range = 0f..32f,
                            onValueChange = { v -> viewModel.updateCustomWatermark { it.copy(borderX = v) } }
                        )
                        ColorPresetRow(
                            label = stringResource(R.string.wm_frame_bg_label, wm.frameBgColor),
                            selectedHex = wm.frameBgColor,
                            presets = FRAME_BG_PRESETS,
                            onSelect = { hex -> viewModel.updateCustomWatermark { it.copy(frameBgColor = hex) } },
                            onCustomHexClick = {
                                hexInput = wm.frameBgColor
                                hexDialogTarget = "frame"
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val ok = viewModel.applyCustomWatermark(wm)
                            snackbarHostState.showSnackbar(
                                context.getString(
                                    if (ok) R.string.wm_toast_applied else R.string.restart_failed
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.wm_apply_restart_btn))
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun WatermarkLivePreview(
    config: CustomWatermarkConfig,
    leftBitmap: Bitmap?,
    rightBitmap: Bitmap?,
    deviceMarketName: String,
    landscape: Boolean,
    lightPhoto: Boolean
) {
    val isFrame = config.layoutMode == "frame"
    val photoRatio = if (landscape) 4f / 3f else 3f / 4f
    val photoBrush = if (lightPhoto) {
        Brush.linearGradient(listOf(Color(0xFFD9E6F2), Color(0xFFF3ECE1), Color(0xFFC5D5E4)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF141824), Color(0xFF283044), Color(0xFF1A1E2B)))
    }

    val titleDisplay = if (config.useDeviceModelName) deviceMarketName else config.titleText
    val subDisplay = when (config.subtitleMode) {
        "exif" -> "24mm  f/1.8  1/100s  ISO100"
        "datetime" -> "2026.12.27 01:30"
        "location" -> "Tokyo, Japan"
        "custom" -> config.subtitleText
        else -> ""
    }

    val titleColor = parseComposeColor(config.titleColor, if (isFrame) Color(0xFF111111) else Color.White)
    val subColor = parseComposeColor(config.subtitleColor, if (isFrame) Color(0x99111111) else Color(0xE0FFFFFF))
    val frameBg = parseComposeColor(config.frameBgColor, Color.White)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
    ) {
        // ColorOS масштабирует baseImageSize=360 по короткой стороне кадра:
        // в портрете 3:4 ширина = 360, в горизонталке 4:3 высота = 360 -> ширина = 480
        val virtualWidth = if (landscape) 480f else 360f
        val scale = maxWidth.value / virtualWidth

        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(photoRatio)
                    .background(photoBrush)
            ) {
                if (!isFrame) {
                    val vAlign = if (config.verticalPosition == "top") Alignment.TopCenter else Alignment.BottomCenter
                    Box(
                        modifier = Modifier
                            .align(vAlign)
                            .fillMaxWidth()
                            .padding(
                                horizontal = (config.borderX * scale).dp,
                                vertical = (config.borderY * scale).dp
                            )
                    ) {
                        WatermarkStripRow(
                            config = config,
                            leftBitmap = leftBitmap,
                            rightBitmap = rightBitmap,
                            titleDisplay = titleDisplay,
                            subDisplay = subDisplay,
                            titleColor = titleColor,
                            subColor = subColor,
                            scale = scale,
                            useShadow = config.textShadow
                        )
                    }
                }
            }

            if (isFrame) {
                val frameH = max(config.frameHeight, max(config.leftImageHeight, config.rightImageHeight) + 12f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((frameH * scale).dp)
                        .background(frameBg)
                        .padding(horizontal = (config.borderX * scale).dp),
                    contentAlignment = Alignment.Center
                ) {
                    WatermarkStripRow(
                        config = config,
                        leftBitmap = leftBitmap,
                        rightBitmap = rightBitmap,
                        titleDisplay = titleDisplay,
                        subDisplay = subDisplay,
                        titleColor = titleColor,
                        subColor = subColor,
                        scale = scale,
                        useShadow = false
                    )
                }
            }
        }
    }
}

@Composable
private fun WatermarkStripRow(
    config: CustomWatermarkConfig,
    leftBitmap: Bitmap?,
    rightBitmap: Bitmap?,
    titleDisplay: String,
    subDisplay: String,
    titleColor: Color,
    subColor: Color,
    scale: Float,
    useShadow: Boolean
) {
    val arrangement = when (config.horizontalAlign) {
        "left" -> Arrangement.Start
        "right" -> Arrangement.End
        else -> Arrangement.Center
    }
    val colAlign = when (config.horizontalAlign) {
        "left" -> Alignment.Start
        "right" -> Alignment.End
        else -> Alignment.CenterHorizontally
    }
    val textShadow = if (useShadow) {
        Shadow(color = Color(0x80000000), offset = Offset(0f, 1.5f), blurRadius = 3f)
    } else null

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (config.leftImageEnabled && leftBitmap != null) {
            val hDp = (config.leftImageHeight * scale).dp
            val wDp = (config.leftImageHeight * config.leftImageAspect * scale).dp
            Image(
                bitmap = leftBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(wDp)
                    .height(hDp)
                    .alpha(config.leftImageAlpha)
            )
            if (titleDisplay.isNotBlank() || subDisplay.isNotBlank() || (config.rightImageEnabled && rightBitmap != null)) {
                Spacer(modifier = Modifier.width((config.leftImageMargin * scale).dp))
            }
        }

        if (titleDisplay.isNotBlank() || subDisplay.isNotBlank()) {
            Column(horizontalAlignment = colAlign) {
                if (titleDisplay.isNotBlank()) {
                    Text(
                        text = titleDisplay,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = titleColor,
                            fontSize = (config.titleSize * scale).coerceAtLeast(6f).sp,
                            fontWeight = FontWeight(config.titleWeight.coerceIn(400, 800)),
                            shadow = textShadow
                        )
                    )
                }
                if (subDisplay.isNotBlank()) {
                    Spacer(modifier = Modifier.height((2f * scale).dp))
                    Text(
                        text = subDisplay,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = subColor,
                            fontSize = (config.subtitleSize * scale).coerceAtLeast(5f).sp,
                            fontWeight = FontWeight.Medium,
                            shadow = textShadow
                        )
                    )
                }
            }
        }

        if (config.rightImageEnabled && rightBitmap != null) {
            if (titleDisplay.isNotBlank() || subDisplay.isNotBlank()) {
                Spacer(modifier = Modifier.width((config.rightImageMargin * scale).dp))
            }
            val hDp = (config.rightImageHeight * scale).dp
            val wDp = (config.rightImageHeight * config.rightImageAspect * scale).dp
            Image(
                bitmap = rightBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(wDp)
                    .height(hDp)
                    .alpha(config.rightImageAlpha)
            )
        }
    }
}

@Composable
private fun StickerEditorCard(
    title: String,
    enabled: Boolean,
    bitmap: Bitmap?,
    heightVal: Float,
    marginVal: Float,
    alphaVal: Float,
    onEnabledChange: (Boolean) -> Unit,
    onPickClick: () -> Unit,
    onClearClick: () -> Unit,
    onHeightChange: (Float) -> Unit,
    onMarginChange: (Float) -> Unit,
    onAlphaChange: (Float) -> Unit
) {
    WmSectionCard(title = title) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        Icons.Filled.AddPhotoAlternate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))
            OutlinedButton(
                onClick = onPickClick,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.wm_pick_image_btn))
            }

            if (bitmap != null) {
                IconButton(onClick = onClearClick) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.wm_clear_image_btn))
                }
            }

            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange
            )
        }

        if (enabled && bitmap != null) {
            Spacer(modifier = Modifier.height(8.dp))
            LabeledSlider(
                label = stringResource(R.string.wm_img_height_label, heightVal.roundToInt()),
                value = heightVal,
                range = 10f..56f,
                onValueChange = onHeightChange
            )
            LabeledSlider(
                label = stringResource(R.string.wm_img_margin_label, marginVal.roundToInt()),
                value = marginVal,
                range = 0f..24f,
                onValueChange = onMarginChange
            )
            LabeledSlider(
                label = stringResource(R.string.wm_img_alpha_label, (alphaVal * 100f).roundToInt()),
                value = alphaVal,
                range = 0.2f..1f,
                onValueChange = onAlphaChange
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}

@Composable
private fun ColorPresetRow(
    label: String,
    selectedHex: String,
    presets: List<String>,
    onSelect: (String) -> Unit,
    onCustomHexClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            presets.forEach { hex ->
                val color = parseComposeColor(hex, Color.White)
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { onSelect(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        val iconTint = if (hex.equals("#FFFFFF", true) || hex.equals("#F4EFE6", true)) Color.Black else Color.White
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            TextButton(onClick = onCustomHexClick) {
                Text("HEX")
            }
        }
    }
}

@Composable
private fun WmSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        colors = CardDefaults.cardColors()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            content()
        }
    }
}

private fun parseComposeColor(hex: String, fallback: Color): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}
