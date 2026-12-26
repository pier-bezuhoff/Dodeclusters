package ui.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import core.geometry.CircleOrLine
import core.geometry.ImaginaryCircle
import core.geometry.Point
import dodeclusters.composeapp.generated.resources.Res
import dodeclusters.composeapp.generated.resources.actions
import dodeclusters.composeapp.generated.resources.add_circle
import dodeclusters.composeapp.generated.resources.cancel
import dodeclusters.composeapp.generated.resources.confirm
import dodeclusters.composeapp.generated.resources.new_blank
import dodeclusters.composeapp.generated.resources.new_document
import dodeclusters.composeapp.generated.resources.open
import dodeclusters.composeapp.generated.resources.open_file
import dodeclusters.composeapp.generated.resources.plus
import dodeclusters.composeapp.generated.resources.rotate_counterclockwise
import dodeclusters.composeapp.generated.resources.save
import dodeclusters.composeapp.generated.resources.save_as
import dodeclusters.composeapp.generated.resources.save_prompt_after_blank_description
import dodeclusters.composeapp.generated.resources.settings
import dodeclusters.composeapp.generated.resources.three_dots_in_angle_brackets
import dodeclusters.composeapp.generated.resources.tool_arg_input_prompt
import dodeclusters.composeapp.generated.resources.tool_arg_parameter_adjustment_prompt
import domain.LoadingState
import domain.ProgressState
import domain.collectLatestWithLifecycle
import domain.collectWithLifecycle
import domain.io.SharingManager
import domain.io.LookupData
import domain.io.OpenFileProcessor
import domain.io.SaveData
import domain.io.SaveFileProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import ui.CustomModalNavigationDrawer
import ui.DisableableButton
import ui.LifecycleEvent
import ui.LoadingOverlay
import ui.MyDrawerState
import ui.OnOffButton
import ui.SimpleButton
import ui.SimpleToolButtonWithTooltip
import ui.SnackbarWithHighlightMarkdown
import ui.ThreeIconButton
import ui.TwoIconButton
import ui.WithTooltip
import ui.editor.dialogs.BiInversionDialog
import ui.editor.dialogs.BlendSettingsDialog
import ui.editor.dialogs.CircleExtrapolationDialog
import ui.editor.dialogs.CircleOrPointInterpolationDialog
import ui.editor.dialogs.ColorPickerDialog
import ui.editor.dialogs.DialogAction
import ui.editor.dialogs.DialogType
import ui.editor.dialogs.LoxodromicMotionDialog
import ui.editor.dialogs.RotationDialog
import ui.editor.dialogs.SaveOptionsDialog
import ui.editor.dialogs.SavePromptDialog
import ui.editor.dialogs.SelectionChoicesInputPopup
import ui.rememberMyDrawerState
import ui.theme.ColorTheme
import ui.theme.DodeclustersColors
import ui.theme.DodeclustersTheme
import ui.theme.adaptiveSizing
import ui.theme.customColors
import ui.theme.extendedColorScheme
import ui.theme.isDarkTheme
import ui.tools.Category
import ui.tools.ITool
import ui.tools.Tool
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

/**
 * @param[ddcFlow] external ddc requests (url params or android implicit intent)
 * @param[keyboardActions] used to pipe keyboard events, null means they will be caught using
 * `Modifier.onPreviewKeyEvent`;
 * create with `MutableSharedFlow()`
 * @param[lifecycleEvents] emits SaveUiState events that prompt to autosave the current state,
 * mechanism, analogous to SavedStateHandle;
 * create with `MutableSharedFlow(replay = 1)`
 * @param[sharingManager] state-backed ddc-sharing implementation, presently only
 * supplied on Wasm after the request to register current user is answered
 * (null -> smol delay -> real implementation)
 */
@Suppress("ParamsComparedByRef")
@Composable
fun EditorScreenRoot(
    openSettings: () -> Unit,
    ddcFlow: StateFlow<LoadingState<String>?>,
    keyboardActions: SharedFlow<KeyboardAction>?,
    lifecycleEvents: SharedFlow<LifecycleEvent>,
    sharingManager: SharingManager?,
    // MAYBE: hoist VM before NavDisplay for persistence?
    viewModel: EditorViewModel = viewModel {
        EditorViewModel(
            sharingManager = sharingManager,
        )
    },
) {
    val coroutineScope = rememberCoroutineScope()
    val ddcContent: LoadingState<String>? by ddcFlow.collectAsStateWithLifecycle()
    val uiState = viewModel.uiState
    val toolsActiveness = viewModel.toolsActiveness
    val canvasState = viewModel.canvasState
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberMyDrawerState(DrawerValue.Closed)
    EditorScreen(
        modifier = if (keyboardActions == null)
        // ig this is only for android w/ keyboard
            Modifier.handleKeyboardActions(viewModel::processKeyboardAction)
        else Modifier,
        snackbarHostState = snackbarHostState,
        drawerState = drawerState,
        toolbarState = uiState.toolbarState,
        toolsActiveness = toolsActiveness,
        ddcContent = ddcContent,
        showUI = uiState.showUI,
        showPanel = uiState.showPanel,
        regionColor = viewModel.currentColor,
        backgroundColor = canvasState.backgroundColor,
        regionManipulationStrategy = viewModel.regionManipulationStrategy,
        partialArgListInfo = viewModel.partialArgListInfo,
        undoIsEnabled = viewModel.undoIsEnabled,
        redoIsEnabled = viewModel.redoIsEnabled,
        openMenu = {
            coroutineScope.launch { drawerState.open() }
        },
        openNewBlank = viewModel::showNewBlankPrompt,
        openFile = viewModel::requestOpenFile,
        showSaveOptionsDialog = {
            viewModel.invokeTool(Tool.Save)
        },
        openSettings = openSettings,
        hidePanel = viewModel::hidePanel,
        undo = viewModel::undo,
        redo = viewModel::redo,
        switchToCategory = { viewModel.selectCategory(it, togglePanel = true) },
        selectTool = { viewModel.selectTool(it, togglePanel = false) },
        selectToolAndTogglePanel = { viewModel.selectTool(it, togglePanel = true) },
        getColorsByMostUsed = viewModel::getColorsByMostUsed,
        editorCanvas = {
            EditorCanvas(viewModel)
        },
    )
    val dialogActions = remember(keyboardActions) {
        keyboardActions?.mapNotNull {
            when (it) {
                KeyboardAction.CANCEL -> DialogAction.DISMISS
                KeyboardAction.CONFIRM -> DialogAction.CONFIRM
                else -> null
            }
        }?.shareIn(coroutineScope, SharingStarted.Eagerly, replay = 0)
    }
    when (uiState.openedDialog) {
        DialogType.REGION_FILL_COLOR_PICKER -> {
            ColorPickerDialog(
                parameters = viewModel.colorPickerParameters.copy(
                    currentColor = viewModel.currentColor,
                    usedColors = viewModel.getColorsByMostUsed(),
                ),
                onCancel = viewModel::dismissRegionColorPicker,
                onConfirm = viewModel::concludeRegionColorPicker,
                dialogActions = dialogActions,
            )
        }
        DialogType.BORDER_COLOR_PICKER -> {
            val initialColor = viewModel.getMostCommonBorderColorInSelection()
                ?: if (viewModel.selection.gCircles.all { viewModel.objects[it] is ImaginaryCircle })
                    DodeclustersColors.fadedRed.copy(alpha = 1f) // imaginary circle
                else
                    MaterialTheme.extendedColorScheme.highAccentColor // free real circle
            ColorPickerDialog(
                parameters = viewModel.colorPickerParameters.copy(
                    currentColor = initialColor,
                    usedColors = viewModel.getColorsByMostUsed(),
                ),
                onCancel = viewModel::closeDialog,
                onConfirm = viewModel::concludeBorderColorPicker,
                dialogActions = dialogActions,
            )
        }
        DialogType.FILL_COLOR_PICKER -> {
            val initialColor = viewModel.getMostCommonFillColorInSelection() ?: viewModel.currentColor
            ColorPickerDialog(
                parameters = viewModel.colorPickerParameters.copy(
                    currentColor = initialColor,
                    usedColors = viewModel.getColorsByMostUsed(),
                ),
                onCancel = viewModel::closeDialog,
                onConfirm = viewModel::concludeFillColorPicker,
                dialogActions = dialogActions,
            )
        }
        DialogType.BACKGROUND_COLOR_PICKER -> {
            val initialColor = canvasState.backgroundColor ?: MaterialTheme.colorScheme.background
            ColorPickerDialog(
                parameters = viewModel.colorPickerParameters.copy(
                    currentColor = initialColor,
                    usedColors = viewModel.getColorsByMostUsed(),
                ),
                onCancel = viewModel::closeDialog,
                onConfirm = viewModel::concludeBackgroundColorPicker,
                dialogActions = dialogActions,
            )
        }
        DialogType.CIRCLE_OR_POINT_INTERPOLATION -> {
            if (viewModel.partialArgListInfo.isFull) {
                val (startObject, endObject) = viewModel.partialArgList!!.args
                    .map { viewModel.getArg(it) }
                if (startObject != null && endObject != null) {
                    CircleOrPointInterpolationDialog(
                        startObject, endObject,
                        onCancel = viewModel::closeDialog,
                        onConfirm = viewModel::confirmDialogSelectedParameters,
                        defaults = viewModel.defaultInterpolationParameters,
                        dialogActions = dialogActions,
                    )
                }
            }
        }
        DialogType.CIRCLE_EXTRAPOLATION -> {
            if (viewModel.partialArgListInfo.isFull == true) {
                val (startCircle, endCircle) = viewModel.partialArgList!!.args
                    .map { viewModel.getArg(it) as CircleOrLine }
                CircleExtrapolationDialog(
                    startCircle, endCircle,
                    onDismissRequest = viewModel::resetCircleExtrapolation,
                    onConfirm = viewModel::completeCircleExtrapolation,
                    defaults = viewModel.defaultExtrapolationParameters,
                )
            }
        }
        DialogType.ROTATION -> {
            if (viewModel.partialArgListInfo.isFull == true) {
                RotationDialog(
                    onCancel = viewModel::closeDialog,
                    onConfirm = viewModel::confirmDialogSelectedParameters,
                    defaults = viewModel.defaultRotationParameters,
                    dialogActions = dialogActions,
                )
            }
        }
        DialogType.BI_INVERSION -> {
            if (viewModel.partialArgListInfo.isFull == true) {
                val (engine1, engine2) = viewModel.partialArgList!!.args
                    .drop(1)
                    .map { viewModel.getArg(it) as? CircleOrLine }
                if (engine1 != null && engine2 != null) {
                    BiInversionDialog(
                        engine1, engine2,
                        onCancel = viewModel::closeDialog,
                        onConfirm = viewModel::confirmDialogSelectedParameters,
                        defaults = viewModel.defaultBiInversionParameters,
                        dialogActions = dialogActions,
                    )
                }
            }
        }
        DialogType.LOXODROMIC_MOTION -> {
            if (viewModel.partialArgListInfo.isFull == true) {
                val (divergencePoint, convergencePoint) = viewModel.partialArgList!!.args
                    .drop(1)
                    .map { viewModel.getArg(it) as? Point }
                if (divergencePoint != null && convergencePoint != null) {
                    LoxodromicMotionDialog(
                        onCancel = viewModel::closeDialog,
                        onConfirm = viewModel::confirmDialogSelectedParameters,
                        defaults = viewModel.defaultLoxodromicMotionParameters,
                        dialogActions = dialogActions,
                    )
                }
            }
        }
        DialogType.SAVE_OPTIONS -> {
            val screenshotableCanvasParameters = remember { ScreenshotableCanvasParameters(
                objectModel = viewModel.objectModel,
                canvasState = canvasState,
                translation = viewModel.translation,
                regions = viewModel.regions,
                mode = viewModel.mode,
                selection = viewModel.selection,
                restrictRegionsToSelection = viewModel.restrictRegionsToSelection,
                isObjectFree = viewModel::isFree,
            ) }
            val customColors = MaterialTheme.customColors
            SaveOptionsDialog(
                screenshotableCanvasParameters = screenshotableCanvasParameters,
                sharingManager = sharingManager,
                saveAsYaml = viewModel::saveAsYaml,
                exportAsSvg = { name ->
                    viewModel.exportAsSvg(name, customColors)
                },
                onCancel = viewModel::closeDialog,
                onConfirm = viewModel::closeDialog,
                onSaved = { saveResult ->
                    viewModel.onSaveFinished(saveResult)
                    coroutineScope.launch { drawerState.close() }
                },
                onSuccessfulShare = {
                    viewModel.showSnackbarMessage(SnackbarMessage.SUCCESSFUL_SHARE)
                },
                onSuccessfulShareOverwrite = {
                    viewModel.showSnackbarMessage(SnackbarMessage.SUCCESSFUL_SHARE_OVERWRITE)
                },
                saveConfig = viewModel.saveConfig,
                yamlSaveRequests = viewModel.saveFileRequests,
                dialogActions = dialogActions,
            )
        }
        DialogType.SAVE_PROMPT -> {
            SavePromptDialog(
                description = stringResource(Res.string.save_prompt_after_blank_description),
                onCancel = viewModel::closeDialog,
                onDontSave = {
                    viewModel.openNewBlank()
                    coroutineScope.launch { drawerState.close() }
                },
                onSave = viewModel::requestSaveFileAs,
            )
        }
        DialogType.BLEND_SETTINGS -> {
            BlendSettingsDialog(
                currentOpacity = canvasState.regionsOpacity,
                currentBlendModeType = canvasState.regionsBlendModeType,
                onCancel = viewModel::closeDialog,
                onConfirm = viewModel::setBlendSettings,
                dialogActions = dialogActions,
            )
        }
        null -> {}
    }
    when (val sm = viewModel.submodeSelectionChoicesInput) {
        is Submode.SelectionChoicesInput ->
            SelectionChoicesInputPopup(
                choices = sm.choices,
                selectChoice = { viewModel.selectFromChoices(it) },
                dismiss = { viewModel.dismissInputSubmode(recordHistory = false) },
            )
        else -> {}
    }
    val density = LocalDensity.current
    LaunchedEffect(density) {
        viewModel.setEpsilon(density)
    }
    LoadExternalDdcContent(viewModel, ddcContent)
    CollectLifecycleEvents(viewModel, lifecycleEvents)
    SubscribeToSettingsAndStartPeriodicAutosave(viewModel)
    val lookupData = LookupData.YAML.copy(
        directory = viewModel.saveConfig.directory,
    )
    OpenFileProcessor(
        lookupData = lookupData,
        onOpen = { content, filename ->
            viewModel.loadDdcFromYaml(content, filename)
            coroutineScope.launch { drawerState.close() }
        },
        openRequests = viewModel.openFileRequests,
    )
    val saveData = SaveData( // name.yml
        name = viewModel.saveConfig.name ?: Tool.Save.DEFAULT_NAME,
        extension = Tool.Save.EXTENSION,
        lastDirectory = viewModel.saveConfig.directory,
        uri = viewModel.saveConfig.uri,
        otherDisplayedExtensions = Tool.Save.otherDisplayedExtensions,
        mimeType = Tool.Save.MIME_TYPE,
        prepareContent = viewModel::saveAsYaml,
    )
    SaveFileProcessor(
        saveData = saveData,
        saveRequests = viewModel.saveFileRequests,
    ) { saveResult ->
        println(if (saveResult.isSuccess) "YAML saved" else "YAML not saved")
        viewModel.onSaveFinished(saveResult)
        coroutineScope.launch { drawerState.close() }
    }
    CollectSnackbarMessages(viewModel, snackbarHostState)
    ReplaceBackgroundDependingOnTheme(viewModel)
    PreloadIcons()
    keyboardActions.collectWithLifecycle { keyboardAction ->
        viewModel.processKeyboardAction(keyboardAction)
    }
    viewModel.drawerOpenCloseRequests.collectWithLifecycle { drawerValue ->
        when (drawerValue) {
            DrawerValue.Open -> drawerState.open()
            DrawerValue.Closed -> drawerState.close()
        }
    }
}

@Composable
private fun EditorScreen(
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    drawerState: MyDrawerState = rememberMyDrawerState(DrawerValue.Closed),
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    ddcContent: LoadingState<String>? = null,
    showUI: Boolean = true,
    showPanel: Boolean = toolbarState.panelNeedsToBeShown,
    regionColor: Color,
    backgroundColor: Color?,
    regionManipulationStrategy: RegionManipulationStrategy,
    partialArgListInfo: PartialArgListInfo,
    undoIsEnabled: Boolean,
    redoIsEnabled: Boolean,
    openMenu: () -> Unit = {},
    openNewBlank: () -> Unit = {},
    openFile: () -> Unit = {},
    showSaveOptionsDialog: () -> Unit = {},
    openSettings: () -> Unit = {},
    hidePanel: () -> Unit = {},
    undo: () -> Unit = {},
    redo: () -> Unit = {},
    switchToCategory: (Category) -> Unit = {},
    selectTool: (Tool) -> Unit = {},
    selectToolAndTogglePanel: (Tool) -> Unit = {},
    getColorsByMostUsed: () -> List<Color>,
    editorCanvas: @Composable (BoxScope.() -> Unit),
) {
    val isLandscape: Boolean = MaterialTheme.adaptiveSizing.isLandscape
    // difference from built-in is no horizontal drag
    CustomModalNavigationDrawer(
        drawerContent = {
            DrawerContent(
                openNewBlank = openNewBlank,
                openFile = openFile,
                showSaveOptionsDialog = showSaveOptionsDialog,
                openSettings = openSettings,
            )
        },
        drawerState = drawerState,
        // disabling gestures makes the drawer unclosable for built-in modal nav drawer
    ) {
        Scaffold(
            modifier = modifier,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    SnackbarWithHighlightMarkdown(data,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        highlightColor = MaterialTheme.extendedColorScheme.highAccentColor,
                        actionContainerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                        actionColor = MaterialTheme.colorScheme.onSecondary,
                        dismissActionContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            },
            floatingActionButton = {
                if (!isLandscape && showUI) {
                    // MAYBE: only inline with any WindowSizeClass is Expanded (i.e. non-mobile)
                    FAB(
                        switchToCreateCategory = { switchToCategory(Category.Create) },
                    )
                }
            },
            floatingActionButtonPosition = FabPosition.End
        ) {
            Surface {
                Box(Modifier.drawBehind {
                    backgroundColor?.let { backgroundColor ->
                        drawRect(backgroundColor, size = size)
                    }
                }) {
                    editorCanvas()
                    if (showUI) {
                        ToolDescription(
                            tool = toolbarState.activeTool,
                            toolIsEnabled = toolsActiveness.isOn(toolbarState.activeTool),
                            regionManipulationStrategy = regionManipulationStrategy,
                            partialArgListInfo = partialArgListInfo,
                            modifier = Modifier.align(Alignment.TopStart),
                        )
                        EditorTopBar(undoIsEnabled = undoIsEnabled, redoIsEnabled = redoIsEnabled, showSaveOptionsDialog = showSaveOptionsDialog, openNewBlank = openNewBlank, openFile = openFile, undo = undo, redo = redo, openMenu = openMenu,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                        if (isLandscape) {
                            ToolbarLandscape(toolbarState = toolbarState, toolsActiveness = toolsActiveness, showPanel = showPanel, regionColor = regionColor, hidePanel = hidePanel, switchToCategory = switchToCategory, selectTool = selectTool, selectToolAndTogglePanel = selectToolAndTogglePanel, getColorsByMostUsed = getColorsByMostUsed,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        } else {
                            ToolbarPortrait(toolbarState = toolbarState, toolsActiveness = toolsActiveness, showPanel = showPanel, regionColor = regionColor, hidePanel = hidePanel, switchToCategory = switchToCategory, selectTool = selectTool, selectToolAndTogglePanel = selectToolAndTogglePanel, getColorsByMostUsed = getColorsByMostUsed,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                        }
                    }
                    when (ddcContent) {
                        is LoadingState.InProgress ->
                            LoadingOverlay(ddcContent)
                        else -> {}
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun EditorScreenPreview() {
    DodeclustersTheme(ColorTheme.DARK) {
        val toolbarState = ToolbarState(
            activeCategory = Category.Drag,
            activeTool = Tool.Drag,
        )
        val toolsActiveness = ToolsActiveness.MOCK.copy(
            activeTool = toolbarState.activeTool,
        )
        EditorScreen(
            drawerState = rememberMyDrawerState(DrawerValue.Closed),
            toolbarState = toolbarState,
            toolsActiveness = toolsActiveness,
            showPanel = false, // cannot show panel when in drag category
            showUI = true,
            regionColor = Color.Blue,
            backgroundColor = null,
            regionManipulationStrategy = RegionManipulationStrategy.REPLACE,
            partialArgListInfo = PartialArgListInfo(
                isNull = true,
                argsSize = 0,
                isFull = false,
                lastArgIsConfirmed = false,
            ),
            undoIsEnabled = true,
            redoIsEnabled = false,
            getColorsByMostUsed = { emptyList() },
            editorCanvas = {
                Canvas(Modifier.fillMaxSize()) {}
            },
        )
    }
}

@Composable
private fun DrawerContent(
    openNewBlank: () -> Unit = {},
    openFile: () -> Unit = {},
    showSaveOptionsDialog: () -> Unit = {},
    openSettings: () -> Unit = {},
) {
    ModalDrawerSheet {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
            ,
        ) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(Res.string.actions),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            NavigationDrawerItem(
                label = { Text(stringResource(Res.string.new_blank)) },
                selected = false,
                onClick = openNewBlank,
                icon = { Icon(painterResource(Res.drawable.new_document), null) },
            )
            NavigationDrawerItem(
                label = { Text(stringResource(Res.string.open)) },
                selected = false,
                onClick = openFile,
                icon = { Icon(painterResource(Res.drawable.open_file), null) },
            )
            NavigationDrawerItem(
                label = { Text(stringResource(Res.string.save_as)) },
                selected = false,
                onClick = showSaveOptionsDialog,
                icon = { Icon(painterResource(Res.drawable.save), null) },
//                badge = { Icon(painterResource(Res.drawable.confirm), null) },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            // light/dark toggle?
            NavigationDrawerItem(
                label = { Text(stringResource(Res.string.settings)) },
                selected = false,
                icon = { Icon(painterResource(Res.drawable.settings), contentDescription = null) },
                onClick = openSettings,
            )
            // about: circled question icon
        }
    }
}

@Suppress("ParamsComparedByRef")
@Composable
private fun LoadExternalDdcContent(
    viewModel: EditorViewModel,
    ddcContent: LoadingState<String>?,
) {
    // MAYBE: allow cancellation atp
    val restoration by viewModel.restoration.collectAsStateWithLifecycle()
    LaunchedEffect(ddcContent, restoration) {
        when (restoration) {
            ProgressState.COMPLETED -> {
                when (ddcContent) {
                    null -> {}
                    is LoadingState.InProgress -> {}
                    is LoadingState.Completed<String> -> {
                        // by default LaunchedEffect is on Dispatchers.Main
                        viewModel.loadDdc(ddcContent.result)
                    }
                    is LoadingState.Error -> {
                        println(ddcContent.exception.message)
                        ddcContent.exception.message?.let { message ->
                            viewModel.showSnackbarMessage(SnackbarMessage.PLACEHOLDER, message)
                        }
                    }
                }
            }
            else -> {}
        }
    }
}

@Suppress("ParamsComparedByRef")
@Composable
private fun CollectLifecycleEvents(
    viewModel: EditorViewModel,
    lifecycleEvents: SharedFlow<LifecycleEvent>,
) {
    // MAYBE: try testing this in MP
//    LocalLifecycleOwner.current.lifecycle.currentStateFlow
    // bc we collect lifecycleEvent we dont repeatOnLifecycle
    LaunchedEffect(lifecycleEvents) {
        lifecycleEvents.collectLatest { event ->
            when (event) {
                LifecycleEvent.SaveUIState -> {
                    viewModel.cacheState()
                }
            }
        }
    }
}

@Suppress("ParamsComparedByRef")
@Composable
private fun CollectSnackbarMessages(
    viewModel: EditorViewModel,
    snackbarHostState: SnackbarHostState,
) {
    viewModel.snackbarMessages.collectLatestWithLifecycle { (message, formatArgs) ->
        val result = snackbarHostState.showSnackbar(
            message = getString(message.messageResource, *formatArgs),
            actionLabel = message.actionLabelResource?.let { getString(it) },
            withDismissAction = message.withDismissAction,
            duration = message.duration,
        )
        when (result) {
            SnackbarResult.ActionPerformed ->
                viewModel.onSnackbarAction(message)
            SnackbarResult.Dismissed -> {}
        }
    }
}

@Suppress("ParamsComparedByRef")
@Composable
private fun SubscribeToSettingsAndStartPeriodicAutosave(
    viewModel: EditorViewModel,
) {
    // maybe debounce
    viewModel.settingsFlow.collectLatestWithLifecycle { newSettings ->
        viewModel.loadSettings(newSettings)
    }
    val settings by viewModel.settingsFlow.collectAsStateWithLifecycle()
    val enablePeriodicAutosave = settings.enablePeriodicAutosave
    val autosavePeriodInSeconds = settings.autosavePeriodInSeconds
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(autosavePeriodInSeconds, enablePeriodicAutosave, lifecycleOwner.lifecycle) {
        if (enablePeriodicAutosave) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.Default) {
                    while (isActive) {
                        delay(autosavePeriodInSeconds.seconds)
                        viewModel.cacheState()
                    }
                }
            }
        }
    }
}

@Suppress("ParamsComparedByRef")
@Composable
private fun ReplaceBackgroundDependingOnTheme(
    viewModel: EditorViewModel,
) {
    val canvasState = viewModel.canvasState
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = MaterialTheme.isDarkTheme
    LaunchedEffect(isDarkTheme, colorScheme) {
        // kinda hacky, predefined bg colors are auto swapped to surface
        if (canvasState.backgroundColor == null ||
            isDarkTheme && canvasState.backgroundColor in listOf(
                DodeclustersColors.lightScheme.surface,
                Color.White,
            ) ||
            !isDarkTheme && canvasState.backgroundColor in listOf(
                DodeclustersColors.darkScheme.surface,
                Color.Black,
                Color(0xff_121212),
            )
        ) {
            viewModel.updateCanvasState { it.copy(
                backgroundColor = colorScheme.surface,
            ) }
            viewModel.forgetUnrecordedChanges()
        }
    }
}

// NOTE: can use preloadImageVector on wasm now instead,
//  but it's effectively the same
/** Loads all tool icons and caches them.
 * Otherwise icons only start being loaded when the corresponding
 * category panel is open (in browser), which is noticeable & jarring
 */
@Composable
private fun PreloadIcons() {
    val categoryList = listOf(
        Category.Drag,
        Category.Multiselect,
        Category.Region,
        Category.Visibility,
        Category.Transform,
        Category.Create,
    )
    val toolList = remember {
        categoryList
            .asSequence()
            .flatMap { it.tools }
            .plus(Category.topbarTools)
            .plus(Category.contextTools)
            .plus(
                listOf(
                    Tool.CollapseHorizontalPanel,
                    Tool.CollapseVerticalPanel,
                )
            ).toSet()
    }
    val icons = remember {
        categoryList
            .asSequence()
            .mapNotNull { it.icon }
            .plus(
                toolList.map { it.icon }
            ).plus(
                toolList.mapNotNull {
                    (it as? ITool.BinaryToggle)?.disabledIcon
                }
            ).plus(
                toolList.mapNotNull {
                    (it as? ITool.TernaryToggle)?.alternativeIcon
                }
            ).plus(
                listOf(
                    // from dialogs
                    Res.drawable.confirm, Res.drawable.cancel,
                    Res.drawable.add_circle, // color-picker:save=add
                    // from canvas HUD
                    Res.drawable.rotate_counterclockwise,
                    Res.drawable.three_dots_in_angle_brackets,
                )
            )
    }
    for (icon in icons) {
        painterResource(icon)
    }
}

@Composable
private fun FAB(
    switchToCreateCategory: () -> Unit,
) {
    // MAYBE: only inline with any WindowSizeClass is Expanded (i.e. non-mobile)
    FloatingActionButton(
        onClick = switchToCreateCategory,
        modifier =
            if (MaterialTheme.adaptiveSizing.isCompactVertically) Modifier
                .size(48.dp)
                .offset(x = 8.dp, y = 16.dp)
            else Modifier,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = CircleShape,
        elevation = FloatingActionButtonDefaults.elevation()
    ) {
        Icon(
            painterResource(Res.drawable.plus),
            stringResource(Category.Create.name),
            Modifier
                .padding(4.dp)
                .size(40.dp)
        )
    }
}

// bridge type to prevent recompositions (which idk why happen)
@Immutable
data class PartialArgListInfo(
    val isNull: Boolean,
    val argsSize: Int,
    val isFull: Boolean,
    val lastArgIsConfirmed: Boolean,
)

@Composable
private fun ToolDescription(
    tool: Tool,
    toolIsEnabled: Boolean,
    regionManipulationStrategy: RegionManipulationStrategy,
    // we do not want to pass parglist itself since it can change continuously triggering recompositions
    partialArgListInfo: PartialArgListInfo,
    modifier: Modifier = Modifier,
) {
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    val isLandscape = MaterialTheme.adaptiveSizing.isLandscape
    val textStyle =
        if (isCompact) MaterialTheme.typography.bodySmall
        else MaterialTheme.typography.titleMedium
    val inputPrompt = stringResource(Res.string.tool_arg_input_prompt)
    val confirmParametersPrompt = stringResource(Res.string.tool_arg_parameter_adjustment_prompt)
    Column(
        modifier
            .offset(x = if (isLandscape) 100.dp else 0.dp) // offsetting left toolbar
            .fillMaxWidth(if (isCompact) 0.45f else 0.5f) // we cant specify max text length, so im doing this
    ) {
        Crossfade(Pair(tool, toolIsEnabled)) { (currentTool, currentToolIsEnabled) ->
            val description = when (currentTool) {
                Tool.RegionFill, Tool.FlowFill ->
                    stringResource(currentTool.description) + " | " +
                        stringResource(regionManipulationStrategy.descriptionPostfixResource)
                is ITool.BinaryToggle ->
                    if (currentToolIsEnabled)
                        stringResource(currentTool.description)
                    else
                        stringResource(currentTool.disabledDescription)
                else -> stringResource(currentTool.description)
            }
//            val descriptionAnnotatedString = HighlightMarkdown.parse(
//                description,
//                highlightColor = MaterialTheme.extendedColorScheme.highAccentColor,
//            )
            Text(
                description,
                modifier
                    .padding(8.dp, 12.dp)
                    .background(
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        MaterialTheme.shapes.extraLarge,
                    )
                    .border(
                        2.dp,
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                        MaterialTheme.shapes.extraLarge,
                    )
                    .padding(16.dp, 8.dp)
                ,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = textStyle,
            )
        }
        val argDescriptions = (tool as? Tool.MultiArg)?.let {
            stringArrayResource(it.argDescriptions)
        }
        val number =
            if (partialArgListInfo.isNull ||
                tool !is Tool.MultiArg ||
                partialArgListInfo.isFull && !partialArgListInfo.lastArgIsConfirmed
            )
                null
            else if (partialArgListInfo.isFull && partialArgListInfo.lastArgIsConfirmed)
                -1 // indicates expr-adj submode
            else if (partialArgListInfo.lastArgIsConfirmed)
                min(partialArgListInfo.argsSize, tool.signature.argTypes.size - 1)
            else
                max(0, partialArgListInfo.argsSize - 1)
        AnimatedContent(Pair(tool, number)) { (currentTool, currentNumber) ->
            if (currentTool is Tool.MultiArg &&
                currentNumber != null &&
                argDescriptions != null &&
                argDescriptions.size > currentNumber
            ) {
                val argDescription =
                    if (currentNumber == -1) null
                else
                    argDescriptions[currentNumber]
                val argPrompt =
                    if (currentNumber == -1)
                        confirmParametersPrompt
                    else
                        "$inputPrompt: $argDescription"
//                val argPromptAnnotatedString = HighlightMarkdown.parse(
//                    argPrompt,
//                    highlightColor = MaterialTheme.extendedColorScheme.highAccentColor,
//                )
                if (!isCompact) {
                    // NOTE: no background, so the contrast on changed bg color can go to zero
                    Text(argPrompt,
                        Modifier.padding(24.dp, 4.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f),
                        textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorTopBar(
    undoIsEnabled: Boolean,
    redoIsEnabled: Boolean,
    openNewBlank: () -> Unit,
    openFile: () -> Unit,
    showSaveOptionsDialog: () -> Unit,
    undo: () -> Unit,
    redo: () -> Unit,
    openMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    val displayAllActions =
        MaterialTheme.adaptiveSizing.isExpandedHorizontally
    val buttonModifier =
        if (isCompact)
            Modifier.padding(4.dp).size(30.dp)
        else
            Modifier.padding(6.dp, 4.dp).size(40.dp)
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = MaterialTheme.colorScheme.onSurface
    val toolbarHeight = if (isCompact) 48.dp else 64.dp
    // bad in portrait, fine in landscape
    Row(modifier
        // NOTE: i might be hallucinating but ive seen this break tooltip positioning, now it works tho (?)
        .offset(x = 24.dp, y = -24.dp) // leave only 1, bottom-left rounded corner
        .background(
            Brush.verticalGradient(
                0.3f to backgroundColor.copy(alpha = 1.0f),
                1f to backgroundColor.copy(alpha = 0.5f),
            ),
            MaterialTheme.shapes.extraLarge,
        )
        .padding(top = 24.dp, end = 24.dp) // offsets the corner-removing offset
        .height(toolbarHeight),
        Arrangement.End,
        Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Spacer(Modifier.width(16.dp))
            if (displayAllActions) {
                SimpleToolButtonWithTooltip(Tool.NewBlank,
                    modifier = buttonModifier,
                    onClick = { openNewBlank() },
                )
                WithTooltip(stringResource(Tool.OpenFile.description)) {
                    IconButton(
                        onClick = openFile,
                        modifier = buttonModifier,
                    ) {
                        Icon(
                            painter = painterResource(Tool.OpenFile.icon),
                            contentDescription = stringResource(Tool.OpenFile.name),
                            modifier = Modifier,
                        )
                    }
                }
            }
            WithTooltip(stringResource(Res.string.save_as)) {
                SimpleButton(
                    iconResource = Res.drawable.save,
                    contentDescription = stringResource(Res.string.save_as),
                    modifier = buttonModifier,
                    onClick = showSaveOptionsDialog,
                )
            }
            VerticalDivider(
                Modifier
                    .padding(horizontal = 8.dp)
                    .fillMaxHeight(0.6f)
                    .align(Alignment.CenterVertically)
            )
            WithTooltip(stringResource(Tool.Undo.description)) {
                DisableableButton(
                    iconResource = Tool.Undo.icon,
                    contentDescription = stringResource(Tool.Undo.name),
                    enabled = undoIsEnabled,
                    modifier = buttonModifier,
                    onClick = undo
                )
            }
            WithTooltip(stringResource(Tool.Redo.description)) {
                DisableableButton(
                    iconResource = Tool.Redo.icon,
                    contentDescription = stringResource(Tool.Redo.name),
                    enabled = redoIsEnabled,
                    modifier = buttonModifier,
                    onClick = redo
                )
            }
            VerticalDivider(Modifier
                .padding(horizontal = 8.dp)
                .fillMaxHeight(0.6f)
                .align(Alignment.CenterVertically)
            )
            SimpleToolButtonWithTooltip(Tool.ToggleMenu,
                modifier = buttonModifier,
                onClick = { openMenu() },
            )
        }
    }
}

@Immutable
private data class CategoryAndPanelState(
    val category: Category,
    val showPanel: Boolean,
)

@Composable
private fun ToolbarPortrait(
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    showPanel: Boolean,
    regionColor: Color,
    hidePanel: () -> Unit,
    switchToCategory: (Category) -> Unit,
    selectTool: (Tool) -> Unit,
    selectToolAndTogglePanel: (Tool) -> Unit,
    getColorsByMostUsed: () -> List<Color>,
    modifier: Modifier = Modifier,
) {
    val targetState = remember(toolbarState, showPanel) {
        CategoryAndPanelState(toolbarState.activeCategory, showPanel)
    }
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Bottom,
    ) {
        AnimatedContent(
            targetState = targetState,
            transitionSpec = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End)
                    .togetherWith(slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start))
            }
        ) { (activeCategory, showPanel) ->
            if (showPanel) {
                // Q: recomposes every selection change for some reason
                HorizontalPanel(
                    activeCategory = activeCategory,
                    toolsActiveness = toolsActiveness,
                    regionColor = regionColor,
                    selectTool = selectTool,
                    getColorsByMostUsed = getColorsByMostUsed,
                    hidePanel = hidePanel,
                    modifier = Modifier.align(Alignment.Start)
                )
            }
        }
        BottomToolbar(
            toolbarState = toolbarState,
            toolsActiveness = toolsActiveness,
            regionColor = regionColor,
            switchToCategory = switchToCategory,
            selectToolAndTogglePanel = selectToolAndTogglePanel,
            modifier = Modifier.align(Alignment.Start),
        )
    }
}

@Composable
private fun ToolbarLandscape(
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    showPanel: Boolean,
    regionColor: Color,
    hidePanel: () -> Unit,
    switchToCategory: (Category) -> Unit,
    selectTool: (Tool) -> Unit,
    selectToolAndTogglePanel: (Tool) -> Unit,
    getColorsByMostUsed: () -> List<Color>,
    modifier: Modifier = Modifier,
) {
    Row(modifier,
        horizontalArrangement = Arrangement.Start
    ) {
        LeftToolbar(
            toolbarState = toolbarState,
            toolsActiveness = toolsActiveness,
            regionColor = regionColor,
            switchToCategory = switchToCategory,
            selectToolAndTogglePanel = selectToolAndTogglePanel,
            modifier = Modifier
//            .zIndex(1f)
                .align(Alignment.CenterVertically),
        )
        AnimatedContent(
            Pair(toolbarState.activeCategory, showPanel),
            transitionSpec = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End)
                    .togetherWith(slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start))
            }
        ) { (activeCategory, showPanel) ->
            if (showPanel) {
                VerticalPanel(
                    activeCategory = activeCategory,
                    toolsActiveness = toolsActiveness,
                    regionColor = regionColor,
                    selectTool = selectTool,
                    getColorsByMostUsed = getColorsByMostUsed,
                    hidePanel = hidePanel,
                    modifier = Modifier.align(Alignment.Top)
                )
            }
        }
    }
}

@Composable
private fun BottomToolbar(
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    regionColor: Color,
    switchToCategory: (Category) -> Unit,
    selectToolAndTogglePanel: (Tool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
//    val scrollState = rememberScrollState()
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = MaterialTheme.colorScheme.onSurface
    val toolbarSize =
        if (isCompact) 48.dp
        else 64.dp
    Row(modifier
//        .horizontalScroll(scrollState)
        .background(
            Brush.verticalGradient(
                0f to backgroundColor.copy(alpha = 0.7f),
                1f to backgroundColor,
            )
        )
        .fillMaxWidth()
        .height(toolbarSize),
        Arrangement.Start,
        Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            listOf(Category.Drag, Category.Multiselect, Category.Region).forEach {
                CategoryButton(it, toolbarState, toolsActiveness, regionColor, switchToCategory, selectToolAndTogglePanel)
            }
            Spacer(Modifier.size(12.dp, 0.dp))
            VerticalDivider(Modifier
                .fillMaxHeight(0.7f)
                .align(Alignment.CenterVertically)
            )
            listOf(Category.Visibility, Category.Colors, Category.Transform).forEach {
                CategoryButton(it, toolbarState, toolsActiveness, regionColor, switchToCategory, selectToolAndTogglePanel)
            }
        }
    }
}

@Composable
private fun LeftToolbar(
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    regionColor: Color,
    switchToCategory: (Category) -> Unit,
    selectToolAndTogglePanel: (Tool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = MaterialTheme.colorScheme.onSurface
    val toolbarSize =
        if (isCompact) 48.dp
        else 64.dp
    Column(
        modifier
            .background(
                Brush.horizontalGradient(
                    0f to backgroundColor,
                    1f to backgroundColor.copy(alpha = 0.7f),
                ),
                MaterialTheme.shapes.extraLarge,
            )
            .width(toolbarSize)
        ,
        Arrangement.Top,
        Alignment.CenterHorizontally,
    ) {
        val dividerPaddings =
            if (isCompact) PaddingValues(vertical = 6.dp)
            else PaddingValues(top = 12.dp) // every CategoryButton already has 12dp high spacer on the top
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            if (isCompact) {
                Spacer(Modifier.height(6.dp))
            }
            listOf(Category.Drag, Category.Multiselect, Category.Region).forEach {
                CategoryButton(it, toolbarState, toolsActiveness, regionColor, switchToCategory, selectToolAndTogglePanel)
            }
            HorizontalDivider(Modifier
                .padding(dividerPaddings)
                .fillMaxWidth(0.7f)
                .align(Alignment.CenterHorizontally)
            )
            listOf(Category.Visibility, Category.Colors, Category.Transform).forEach {
                CategoryButton(it, toolbarState, toolsActiveness, regionColor, switchToCategory, selectToolAndTogglePanel)
            }
            HorizontalDivider(Modifier
                .padding(dividerPaddings)
                .fillMaxWidth(0.7f)
                .align(Alignment.CenterHorizontally)
            )
            CategoryButton(Category.Create, toolbarState, toolsActiveness, regionColor, switchToCategory, selectToolAndTogglePanel)
            Spacer(Modifier.height(
                if (isCompact) 6.dp else 12.dp
            ))
        }
    }
}

/**
 * @param[iconModifier] modifier applied to Icon, note that it is `= `[modifier] by default
 */
@Composable
private fun CategoryButton(
    category: Category,
    toolbarState: ToolbarState,
    toolsActiveness: ToolsActiveness,
    regionColor: Color,
    switchToCategory: (Category) -> Unit,
    selectToolAndTogglePanel: (Tool) -> Unit,
    modifier: Modifier = Modifier
        .padding(4.dp)
        .size(
            if (MaterialTheme.adaptiveSizing.isCompact) 36.dp
            else 40.dp
        )
    ,
    iconModifier: Modifier = modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = LocalContentColor.current,
) {
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    if (!isCompact)
        Spacer(Modifier.size(12.dp, 12.dp))
    val defaultTool = toolbarState.getDefaultTool(category)
    if (defaultTool == null) {
        require(category.icon != null) { "no category.icon or category.default specified" }
        val name = stringResource(category.name)
        WithTooltip(name) {
            SimpleButton(
                iconResource = category.icon,
                contentDescription = name,
                modifier = modifier,
                iconModifier = iconModifier,
                containerColor = containerColor,
                contentColor = contentColor,
                onClick = { switchToCategory(category) }
            )
        }
    } else {
        Crossfade(defaultTool) { currentDefaultTool ->
            ToolButton(
                tool = currentDefaultTool,
                enabled = toolsActiveness.isOn(currentDefaultTool),
                alternative = toolsActiveness.isAlternativeOn(currentDefaultTool),
                regionColor = regionColor,
                modifier = modifier,
                iconModifier = iconModifier,
                containerColor = containerColor,
                contentColor = contentColor,
                onClick = { selectToolAndTogglePanel(it) }
            )
        }
    }
}

// MAYBE: just make individual panel for every category instead of generalization
@Composable
private fun HorizontalPanel(
    activeCategory: Category,
    toolsActiveness: ToolsActiveness,
    regionColor: Color,
    modifier: Modifier = Modifier,
    selectTool: (Tool) -> Unit = {},
    getColorsByMostUsed: () -> List<Color> = { emptyList() },
    hidePanel: () -> Unit = {},
) {
    // shown on the top of the bottom toolbar
    // scrollable lazy row, w = wrap content
    // can be shown or hidden with a collapse button at the end
    require(activeCategory.tools.size > 1)
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    val toolModifier =
        if (isCompact) Modifier.padding(4.dp).size(30.dp)
        else Modifier
    // scrollable row + highlight selected tool
    val scrollState = rememberScrollState()
    // mb wrap in a surface
    Row(modifier = modifier
        .horizontalScroll(scrollState)
        .offset(x = -24.dp) // hide round corners to the left
        .background(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            MaterialTheme.shapes.extraLarge,
        )
        .padding(start = 24.dp),
    ) {
        Spacer(Modifier.width(8.dp))
        for (tool in activeCategory.tools) {
            ToolButton(
                tool = tool,
                enabled = toolsActiveness.isOn(tool),
                alternative = toolsActiveness.isAlternativeOn(tool),
                regionColor = regionColor,
                modifier = toolModifier,
                onClick = selectTool
            )
        }
        if (activeCategory is Category.Region) { // || category is Category.Colors) {
            VerticalDivider(Modifier
                .height(40.dp)
                .padding(horizontal = 8.dp)
                .align(Alignment.CenterVertically)
            )
            val colorsByMostUsed = getColorsByMostUsed()
            for (color in colorsByMostUsed) {
                AppliedColorButton(
                    color = color,
                    modifier = toolModifier,
                    iconModifier = toolModifier,
                    onClick = selectTool
                )
            }
        }
        SimpleToolButtonWithTooltip(Tool.CollapseHorizontalPanel,
            modifier = toolModifier.padding(4.dp),
            iconModifier = toolModifier,
            onClick = { hidePanel() }
        )
    }
//    LaunchedEffect(viewModel.activeTool) {
//        scrollState.animateScrollTo(viewModel.activeCategory.tools) // probs?
//    }
}

@Composable
private fun VerticalPanel(
    activeCategory: Category,
    toolsActiveness: ToolsActiveness,
    regionColor: Color,
    modifier: Modifier = Modifier,
    selectTool: (Tool) -> Unit = {},
    getColorsByMostUsed: () -> List<Color> = { emptyList() },
    hidePanel: () -> Unit = {},
) {
    // shown on the top of the bottom toolbar
    // scrollable lazy row, w = wrap content
    // can be shown or hidden with a collapse button at the end
    require(activeCategory.tools.size > 1)
    val isCompact = MaterialTheme.adaptiveSizing.isCompact
    val toolModifier =
        if (isCompact) Modifier.padding(4.dp).size(30.dp)
        else Modifier
    // scrollable row + highlight selected tool
    val scrollState = rememberScrollState()
    Column(
        modifier
            .padding(start = 8.dp)
            .verticalScroll(scrollState)
            .background(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                MaterialTheme.shapes.extraLarge,
            )
        ,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        for (tool in activeCategory.tools) {
            ToolButton(
                tool = tool,
                enabled = toolsActiveness.isOn(tool),
                alternative = toolsActiveness.isAlternativeOn(tool),
                regionColor = regionColor,
                modifier = toolModifier,
                onClick = selectTool
            )
        }
        if (activeCategory is Category.Region) {
            HorizontalDivider(Modifier
                .width(40.dp)
                .padding(vertical = 8.dp)
                .align(Alignment.CenterHorizontally)
            )
            val colorsByMostUsed = getColorsByMostUsed()
            for (color in colorsByMostUsed) {
                AppliedColorButton(
                    color = color,
                    modifier = toolModifier,
                    iconModifier = toolModifier,
                    onClick = selectTool
                )
            }
        }
        SimpleToolButtonWithTooltip(Tool.CollapseVerticalPanel,
            modifier = toolModifier.padding(4.dp),
            iconModifier = toolModifier,
            onClick = { hidePanel() }
        )
    }
}

/**
 * All-included [tool]-type multiplexer
 * @param[regionColor] only used for Palette color
 * @param[iconModifier] modifier applied to Icon, note that it is `= `[modifier] by default
 */
@Composable
private fun ToolButton(
    tool: Tool,
    enabled: Boolean,
    alternative: Boolean,
    regionColor: Color,
    modifier: Modifier = Modifier.padding(4.dp),
    iconModifier: Modifier = modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = LocalContentColor.current,
    onClick: (Tool) -> Unit,
) {
    val iconResource = tool.icon
    val name = stringResource(tool.name)
    val description = when (tool) {
        is ITool.TernaryToggle ->
            if (!enabled)
                stringResource(tool.disabledDescription)
            else if (alternative)
                stringResource(tool.alternativeDescription)
            else
                stringResource(tool.description)
        is ITool.BinaryToggle ->
            if (enabled)
                stringResource(tool.description)
            else
                stringResource(tool.disabledDescription)
        else -> stringResource(tool.description)
    }
    val callback = { onClick(tool) }
    WithTooltip(description) {
        when (tool) {
            Tool.Palette -> {
                PaletteButton(
                    selectedColor = regionColor,
                    modifier = modifier,
                    iconModifier = iconModifier,
                    onClick = callback
                )
            }
            is Tool.AppliedColor -> {
                IconButton(
                    onClick = callback,
                    modifier = modifier,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = containerColor,
                        contentColor = contentColor,
                    )
                ) {
                    Icon(
                        painter = painterResource(iconResource),
                        contentDescription = name,
                        modifier = iconModifier,
                        tint = tool.color,
                    )
                }
            }
            is ITool.TernaryToggle -> {
                ThreeIconButton(
                    iconResource = iconResource,
                    alternativeIconResource = tool.alternativeIcon,
                    disabledIconResource = tool.disabledIcon,
                    contentDescription = name,
                    enabled = enabled,
                    alternative = alternative,
                    modifier = modifier,
                    iconModifier = iconModifier,
                    containerColor = containerColor,
                    contentColor = contentColor,
                    onClick = callback
                )
            }
            is ITool.InstantAction -> {
                SimpleButton(
                    iconResource = iconResource,
                    contentDescription = name,
                    modifier = modifier,
                    iconModifier = iconModifier,
                    containerColor = containerColor,
                    contentColor = contentColor,
                    onClick = callback
                )
            }
            is ITool.BinaryToggle -> {
                if (tool.disabledIcon == null) {
                    OnOffButton(
                        iconResource = iconResource,
                        contentDescription = name,
                        isOn = enabled,
                        modifier = modifier,
                        iconModifier = iconModifier,
                        containerColor = containerColor,
                        contentColor = contentColor,
                        onClick = callback
                    )
                } else {
                    TwoIconButton(
                        iconResource = iconResource,
                        disabledIconResource = tool.disabledIcon!!,
                        contentDescription = name,
                        enabled = enabled,
                        modifier = modifier,
                        iconModifier = iconModifier,
                        containerColor = containerColor,
                        contentColor = contentColor,
                        onClick = callback
                    )
                }
            }
//            else -> never("$tool")
        }
    }
}

@Composable
private fun PaletteButton(
    selectedColor: Color,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val iconColor =
        if (selectedColor.luminance() > 0.2) {
            DodeclustersColors.darkestGray
        } else DodeclustersColors.lightestWhite
    IconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors().copy(
            containerColor = selectedColor,
            contentColor = iconColor
        )
    ) {
        Icon(
            painterResource(Tool.Palette.icon),
            contentDescription = stringResource(Tool.Palette.name),
            modifier = iconModifier,
        )
    }
}

@Composable
private fun AppliedColorButton(
    color: Color,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    onClick: (Tool.AppliedColor) -> Unit,
) {
    val tool = Tool.AppliedColor(color)
    val icon = painterResource(tool.icon)
    val name = stringResource(tool.name)
    val description = stringResource(tool.description)
    WithTooltip(description) {
        IconButton(
            onClick = { onClick(tool) },
            modifier = modifier,
        ) {
            Icon(
                icon,
                contentDescription = name,
                modifier = iconModifier,
                tint = tool.color,
            )
        }
    }
}