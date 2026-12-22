package app.olauncher.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.BuildConfig
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.ClockAccents
import app.olauncher.data.ClockFonts
import app.olauncher.data.ClockStyle
import app.olauncher.data.Constants
import app.olauncher.data.HomeStyle
import app.olauncher.data.LateQuotes
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogClockQuoteBinding
import app.olauncher.databinding.DialogClockSizeBinding
import app.olauncher.databinding.DialogNotWorkingBinding
import app.olauncher.databinding.DialogTextSizeBinding
import app.olauncher.databinding.FragmentSettingsBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.createDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isAccessServiceEnabled
import app.olauncher.helper.isDarkThemeOn
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isOlauncherDefault
import app.olauncher.helper.isTablet
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openUrl
import app.olauncher.helper.rateApp
import app.olauncher.helper.setPlainWallpaper
import app.olauncher.helper.shareApp
import app.olauncher.helper.OlDialog
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.showToast
import app.olauncher.listener.DeviceAdmin
import app.olauncher.ui.clock.AxxClockView
import app.olauncher.ui.coded.CodedHomeStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

class SettingsFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var componentName: ComponentName

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val showPentastic = System.currentTimeMillis() % 2 == 0L
    private var dialog: OlDialog? = null
    private var pendingApiExport: String? = null
    private var apiExportContext: Context? = null
    private val exportHomeApi = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val api = pendingApiExport
        val ctx = apiExportContext
        pendingApiExport = null
        apiExportContext = null
        if (uri == null || api == null || ctx == null) return@registerForActivityResult
        runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(api.toByteArray(Charsets.UTF_8))
                output.flush()
            } ?: error("Unable to open destination")
            ctx.showToast(R.string.home_api_exported)
        }.onFailure {
            runCatching { ctx.contentResolver.delete(uri, null, null) }
            ctx.showToast(it.message ?: ctx.getString(R.string.coded_home_error))
        }
    }
    private val importCodedHome = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context?.applicationContext ?: return@registerForActivityResult
        runCatching {
            CodedHomeStore.importHtml(ctx, uri)
        }.onSuccess { name ->
            ctx.showToast(ctx.getString(R.string.coded_home_imported, name))
        }.onFailure {
            ctx.showToast(it.message ?: ctx.getString(R.string.coded_home_error))
        }
    }

    companion object {
        private const val CLOCK_FONT_MENU_BASE = 2000
        private const val CLOCK_ACCENT_MENU_BASE = 3000
        private const val LATE_QUOTE_MENU_BASE = 4000
        private const val LATE_QUOTE_CUSTOM = 4999
        private const val HOME_STYLE_MENU_BASE = 5000
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")
        viewModel.isOlauncherDefault()

        deviceManager = requireContext().getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(requireContext(), DeviceAdmin::class.java)
        checkAdminPermission()

        binding.homeAppsNum.text = prefs.homeAppsNum.toString()
        populateHomeStyle()
        populateKeyboardText()
        populateScreenTimeOnOff()
        populateLockSettings()
        // Home button for recents feature disabled
        // populateHomeButtonRecents()
        populateWallpaperText()
        populateBlackBackground()
        populateBagIntro()
        populateAppThemeText()
        populateTextSize()
        populateBoldFont()
        populateAlignment()
        populateStatusBar()
        populateDateTime()
        populateClockSettings()
        populateSwipeApps()
        populateActionHints()
        initClickListeners()
        initObservers()

        if (showPentastic)
            binding.footer.text = getText(R.string.new_app_minimal_todo_lists)
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.olauncherHiddenApps -> showHiddenApps()
            R.id.screenTimeOnOff -> viewModel.showDialog.postValue(Constants.Dialog.DIGITAL_WELLBEING)
            R.id.appInfo -> openAppInfo(requireContext(), Process.myUserHandle(), BuildConfig.APPLICATION_ID)
            R.id.setLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.toggleLock -> toggleLockMode()
            // Home button for recents feature disabled
            // R.id.homeButtonRecents -> toggleHomeButtonRecents()
            R.id.autoShowKeyboard -> toggleKeyboardText()
            R.id.homeStyle -> showHomeStyleMenu(view)
            R.id.homeAppsNum -> showHomeAppsNumMenu(view)
            R.id.editCodedHome -> showCodedHomeEditor()
            R.id.importCodedHome -> importCodedHome.launch(arrayOf("*/*"))
            R.id.exportHomeApi -> prepareApiExport()
            R.id.dailyWallpaperUrl -> requireContext().openUrl(prefs.dailyWallpaperUrl)
            R.id.dailyWallpaper -> toggleDailyWallpaperUpdate()
            R.id.blackBackground -> toggleBlackBackground()
            R.id.bagIntro -> toggleBagIntro()
            R.id.alignment -> showAlignmentMenu(view)
            R.id.statusBar -> toggleStatusBar()
            R.id.dateTime -> showDateTimeMenu(view)
            R.id.appThemeText -> showAppThemeMenu(view, showSystem = false)
            R.id.textSizeValue -> showTextSizeDialog()
            R.id.boldFont -> toggleBoldFont()
            R.id.clockStyle -> showClockStylePicker()
            R.id.clockFont -> showClockFontMenu(view)
            R.id.clockSizeValue -> showClockSizeDialog()
            R.id.clockAccent -> showClockAccentMenu(view)
            R.id.lateGravity -> toggleLateGravity()
            R.id.lateQuote -> showLateQuoteMenu(view)
            R.id.showSeconds -> toggleShowSeconds()

            R.id.swipeLeftApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_LEFT_APP)
            R.id.swipeRightApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_RIGHT_APP)

            R.id.aboutOlauncher -> {
                prefs.aboutClicked = true
                requireContext().openUrl(Constants.URL_ABOUT_OLAUNCHER)
            }

            R.id.share -> requireActivity().shareApp()
            R.id.rate -> {
                prefs.rateClicked = true
                requireActivity().rateApp()
            }

            R.id.twitter -> requireContext().openUrl(Constants.URL_TWITTER_TANUJ)
            R.id.github -> requireContext().openUrl(Constants.URL_OLAUNCHER_GITHUB)
            R.id.privacy -> requireContext().openUrl(Constants.URL_OLAUNCHER_PRIVACY)
            R.id.ladybug -> releaseLadybug()
            R.id.footer -> {
                requireContext().openUrl(
                    if (showPentastic) Constants.URL_PENTASTIC else Constants.URL_NTS
                )
            }
        }
    }

    private fun releaseLadybug() {
        val ladybug = binding.ladybug
        if (!ladybug.isClickable) return

        ladybug.isClickable = false
        if (Random.nextBoolean()) playLadybugFart()
        val direction = if (System.currentTimeMillis() % 2 == 0L) 1f else -1f

        ladybug.animate()
            .rotationBy(-9f)
            .scaleX(0.72f)
            .scaleY(1.1f)
            .setDuration(90)
            .withEndAction {
                ladybug.animate()
                    .rotationBy(17f)
                    .scaleX(1.08f)
                    .scaleY(0.92f)
                    .setDuration(90)
                    .withEndAction {
                        ladybug.animate()
                            .translationX(direction * 42.dpToPx())
                            .translationY((-150).dpToPx().toFloat())
                            .rotationBy(direction * 26f)
                            .scaleX(0.3f)
                            .scaleY(0.3f)
                            .alpha(0f)
                            .setDuration(720)
                            .setInterpolator(AccelerateInterpolator(1.4f))
                            .withEndAction {
                                ladybug.visibility = View.INVISIBLE
                            }
                            .start()
                    }
                    .start()
            }
            .start()
    }

    private fun playLadybugFart() {
        val ctx = context?.applicationContext ?: return
        runCatching {
            val player = MediaPlayer.create(ctx, R.raw.ladybug_fart) ?: return
            player.setOnCompletionListener { it.release() }
            player.setOnErrorListener { mp, _, _ ->
                mp.release()
                true
            }
            player.start()
        }
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.alignment -> {
                prefs.appLabelAlignment = prefs.homeAlignment
                findNavController().navigate(R.id.action_settingsFragment_to_appListFragment)
                requireContext().showToast(getString(R.string.alignment_changed))
            }

            R.id.dailyWallpaper -> removeWallpaper()
            R.id.appThemeText -> showAppThemeMenu(view, showSystem = true)
            R.id.swipeLeftApp -> toggleSwipeLeft()
            R.id.swipeRightApp -> toggleSwipeRight()
            R.id.toggleLock -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Turning the service off needs no disclosure, turning it on does
                if (isAccessServiceEnabled(requireContext()))
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                else
                    showAccessibilityDialog()
            }
        }
        return true
    }

    private fun initClickListeners() {
        binding.olauncherHiddenApps.setOnClickListener(this)
        binding.appInfo.setOnClickListener(this)
        binding.setLauncher.setOnClickListener(this)
        binding.aboutOlauncher.setOnClickListener(this)
        binding.autoShowKeyboard.setOnClickListener(this)
        binding.toggleLock.setOnClickListener(this)
        // Home button for recents feature disabled
        // binding.homeButtonRecents.setOnClickListener(this)
        binding.homeStyle.setOnClickListener(this)
        binding.homeAppsNum.setOnClickListener(this)
        binding.editCodedHome.setOnClickListener(this)
        binding.importCodedHome.setOnClickListener(this)
        binding.exportHomeApi.setOnClickListener(this)
        binding.screenTimeOnOff.setOnClickListener(this)
        binding.dailyWallpaperUrl.setOnClickListener(this)
        binding.dailyWallpaper.setOnClickListener(this)
        binding.blackBackground.setOnClickListener(this)
        binding.bagIntro.setOnClickListener(this)
        binding.alignment.setOnClickListener(this)
        binding.statusBar.setOnClickListener(this)
        binding.dateTime.setOnClickListener(this)
        binding.swipeLeftApp.setOnClickListener(this)
        binding.swipeRightApp.setOnClickListener(this)
        binding.appThemeText.setOnClickListener(this)
        binding.textSizeValue.setOnClickListener(this)
        binding.boldFont.setOnClickListener(this)
        binding.clockStyle.setOnClickListener(this)
        binding.clockFont.setOnClickListener(this)
        binding.clockSizeValue.setOnClickListener(this)
        binding.clockAccent.setOnClickListener(this)
        binding.lateGravity.setOnClickListener(this)
        binding.lateQuote.setOnClickListener(this)
        binding.showSeconds.setOnClickListener(this)

        binding.share.setOnClickListener(this)
        binding.rate.setOnClickListener(this)
        binding.twitter.setOnClickListener(this)
        binding.github.setOnClickListener(this)
        binding.privacy.setOnClickListener(this)
        binding.ladybug.setOnClickListener(this)
        binding.footer.setOnClickListener(this)

        binding.dailyWallpaper.setOnLongClickListener(this)
        binding.alignment.setOnLongClickListener(this)
        binding.appThemeText.setOnLongClickListener(this)
        binding.swipeLeftApp.setOnLongClickListener(this)
        binding.swipeRightApp.setOnLongClickListener(this)
        binding.toggleLock.setOnLongClickListener(this)
    }

    private fun initObservers() {
        if (prefs.firstSettingsOpen) {
            viewModel.showDialog.postValue(Constants.Dialog.ABOUT)
            prefs.firstSettingsOpen = false
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner) {
            if (it) {
                binding.setLauncher.text = getString(R.string.change_default_launcher)
                prefs.toShowHintCounter += 1
            }
        }
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            populateAlignment()
        }
        viewModel.updateSwipeApps.observe(viewLifecycleOwner) {
            populateSwipeApps()
        }
    }

    // Popup menus

    private fun showHomeAppsNumMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                for (num in 0..8) menu.add(Menu.NONE, num, num, num.toString())
            }
        ) { item -> updateHomeAppsNum(item.itemId) }
    }

    private fun showDateTimeMenu(anchor: View) {
        anchor.showPopupMenu(R.menu.date_time) { item ->
            when (item.itemId) {
                R.id.dateTimeOn -> toggleDateTime(Constants.DateTime.ON)
                R.id.dateTimeOff -> toggleDateTime(Constants.DateTime.OFF)
                R.id.dateOnly -> toggleDateTime(Constants.DateTime.DATE_ONLY)
            }
        }
    }

    private fun showAlignmentMenu(anchor: View) {
        anchor.showPopupMenu(
            R.menu.alignment,
            configure = { menu ->
                menu.findItem(R.id.alignmentBottom).setTitle(
                    if (prefs.homeBottomAlignment) R.string.bottom_on else R.string.bottom_off
                )
            }
        ) { item ->
            when (item.itemId) {
                R.id.alignmentLeft -> viewModel.updateHomeAlignment(Gravity.START)
                R.id.alignmentCenter -> viewModel.updateHomeAlignment(Gravity.CENTER)
                R.id.alignmentRight -> viewModel.updateHomeAlignment(Gravity.END)
                R.id.alignmentBottom -> updateHomeBottomAlignment()
            }
        }
    }

    // "System" stays hidden unless the row is long pressed
    private fun showAppThemeMenu(anchor: View, showSystem: Boolean) {
        anchor.showPopupMenu(
            R.menu.app_theme,
            configure = { menu -> menu.findItem(R.id.themeSystem).isVisible = showSystem }
        ) { item ->
            when (item.itemId) {
                R.id.themeLight -> updateTheme(AppCompatDelegate.MODE_NIGHT_NO)
                R.id.themeDark -> updateTheme(AppCompatDelegate.MODE_NIGHT_YES)
                R.id.themeSystem -> updateTheme(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }
    }

    // Dialogs

    private fun showDialog(newDialog: OlDialog) {
        dialog?.dismiss()
        dialog = newDialog
        newDialog.showRespectingStatusBar()
    }

    private fun showTextSizeDialog() {
        var stepper: DialogTextSizeBinding? = null
        val dialog = requireContext().createDialog(R.string.text_size, R.string.okay) { container ->
            DialogTextSizeBinding.inflate(layoutInflater, container, false).also { stepper = it }.root
        }
        stepper?.apply {
            textSizeCurrent.text = formatScale(pendingOrCurrentTextSizeScale())
            textSizeMinus.setOnClickListener { adjustTextSizePreview(-0.1f, this) }
            textSizePlus.setOnClickListener { adjustTextSizePreview(0.1f, this) }
        }
        dialog.setOnDismissListener { applyTextSizeScale() }
        showDialog(dialog)
    }

    // Play policy: prominent disclosure and an explicit Accept before sending the user to
    // accessibility settings. Not now, the close icon, back or tapping outside never count as consent.
    private fun showAccessibilityDialog() {
        showDialog(
            requireContext().createDialog(
                title = R.string.accessibility_permission,
                action = R.string.accept,
                message = R.string.accessibility_disclosure,
                neutral = R.string.not_now,
                onAction = { openAccessibilityService() },
            ) { container ->
                DialogNotWorkingBinding.inflate(layoutInflater, container, false).root.apply {
                    setOnClickListener { requireContext().openUrl(Constants.URL_DOUBLE_TAP) }
                }
            }
        )
    }

    private fun toggleSwipeLeft() {
        prefs.swipeLeftEnabled = !prefs.swipeLeftEnabled
        if (prefs.swipeLeftEnabled) {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_left_app_enabled))
        } else {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_left_app_disabled))
        }
    }

    private fun toggleSwipeRight() {
        prefs.swipeRightEnabled = !prefs.swipeRightEnabled
        if (prefs.swipeRightEnabled) {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_right_app_enabled))
        } else {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_right_app_disabled))
        }
    }

    private fun toggleStatusBar() {
        prefs.showStatusBar = !prefs.showStatusBar
        populateStatusBar()
    }

    private fun populateStatusBar() {
        if (prefs.showStatusBar) {
            requireActivity().window.showStatusBar()
            binding.statusBar.text = getString(R.string.on)
        } else {
            requireActivity().window.hideStatusBar()
            binding.statusBar.text = getString(R.string.off)
        }
    }

    private fun toggleDateTime(selected: Int) {
        prefs.dateTimeVisibility = selected
        populateDateTime()
        viewModel.toggleDateTime()
    }

    private fun populateDateTime() {
        binding.dateTime.text = getString(
            when (prefs.dateTimeVisibility) {
                Constants.DateTime.DATE_ONLY -> R.string.date
                Constants.DateTime.ON -> R.string.on
                else -> R.string.off
            }
        )
    }

    private fun populateHomeStyle() {
        binding.homeStyle.text = homeStyleLabel(HomeStyle.from(prefs.homeStyle))
    }

    private fun homeStyleLabel(style: HomeStyle): String = getString(
        when (style) {
            HomeStyle.CLASSIC -> R.string.home_style_classic
            HomeStyle.ZEN -> R.string.home_style_zen
            HomeStyle.ESSENTIAL -> R.string.home_style_essential
            HomeStyle.HUD -> R.string.home_style_hud
            HomeStyle.SOMETHING -> R.string.home_style_something
            HomeStyle.CODED -> R.string.home_style_coded
        }
    )

    private fun showHomeStyleMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                HomeStyle.entries.forEachIndexed { index, style ->
                    menu.add(Menu.NONE, HOME_STYLE_MENU_BASE + index, index, homeStyleLabel(style)).apply {
                        isCheckable = true
                        isChecked = prefs.homeStyle == style.key
                    }
                }
            }
        ) { item ->
            val style = HomeStyle.entries.getOrNull(item.itemId - HOME_STYLE_MENU_BASE) ?: return@showPopupMenu
            applyHomeStyle(style)
        }
    }

    private fun applyHomeStyle(style: HomeStyle) {
        style.apply(prefs)
        prefs.homeStyle = style.key
        binding.homeStyle.text = homeStyleLabel(style)
        binding.homeAppsNum.text = prefs.homeAppsNum.toString()
        populateDateTime()
        populateStatusBar()
        populateClockSettings()
        populateAlignment()
        viewModel.updateHomeAlignment(prefs.homeAlignment)
        viewModel.refreshHome(true)
    }

    private fun showCodedHomeEditor() {
        val context = requireContext()
        val input = EditText(context).apply {
            setText(CodedHomeStore.readIndex(context))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(context.getColorFromAttr(R.attr.primaryColor))
            setHintTextColor(context.getColorFromAttr(R.attr.primaryColorTrans50))
            setPadding(8.dpToPx(), 8.dpToPx(), 8.dpToPx(), 8.dpToPx())
            isSingleLine = false
            setHorizontallyScrolling(false)
            isVerticalScrollBarEnabled = true
            background = null
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(input, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 380.dpToPx()))
        }
        val editor = context.createDialog(
            title = R.string.coded_home_editor,
            action = R.string.save,
            neutral = R.string.reset,
            onNeutral = {
                CodedHomeStore.reset(context)
                context.showToast(R.string.coded_home_reset)
            },
            onAction = {
                CodedHomeStore.writeIndex(context, input.text.toString())
                context.showToast(R.string.coded_home_saved)
            },
            content = {
                scroll.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    380.dpToPx(),
                )
                scroll
            },
        )
        editor.showRespectingStatusBar()
    }

    private fun prepareApiExport() {
        val context = requireContext().applicationContext
        runCatching { CodedHomeStore.readApi(context) }
            .onSuccess { api ->
                pendingApiExport = api
                apiExportContext = context
                exportHomeApi.launch("Axx-Coded-Home-API.txt")
            }
            .onFailure {
                context.showToast(it.message ?: context.getString(R.string.coded_home_error))
            }
    }

    private fun populateClockSettings() {
        binding.clockStyle.text = clockStyleLabel(ClockStyle.from(prefs.clockStyle))
        binding.clockFont.text = ClockFonts.find(prefs.clockFont).label
        binding.clockSizeValue.text = formatScale(prefs.clockScale)
        binding.clockAccent.text = ClockAccents.find(prefs.clockAccent).label
        binding.lateGravity.text = getString(if (prefs.lateGravity) R.string.on else R.string.off)
        binding.lateQuote.text = getString(if (prefs.lateQuote.isBlank()) R.string.auto else R.string.custom)
        binding.showSeconds.text = getString(if (prefs.showSeconds) R.string.on else R.string.off)
    }

    private fun clockStyleLabel(style: ClockStyle): String = getString(
        when (style) {
            ClockStyle.DIGITAL -> R.string.clock_style_digital
            ClockStyle.ANALOG -> R.string.clock_style_analog
            ClockStyle.SPINNING -> R.string.clock_style_spinning
            ClockStyle.LATE -> R.string.clock_style_late
            ClockStyle.CASINO -> R.string.clock_style_casino
            ClockStyle.ROUND -> R.string.clock_style_round
            ClockStyle.RAIL -> R.string.clock_style_rail
            ClockStyle.ROMAN -> R.string.clock_style_roman
            ClockStyle.ASTRAL -> R.string.clock_style_astral
            ClockStyle.VFD -> R.string.clock_style_vfd
            ClockStyle.MAGIC -> R.string.clock_style_magic
            ClockStyle.ECLIPSE -> R.string.clock_style_eclipse
            ClockStyle.WRIST -> R.string.clock_style_wrist
            ClockStyle.CUSHION -> R.string.clock_style_cushion
            ClockStyle.FANGS -> R.string.clock_style_fangs
            ClockStyle.CRAZY_HOURS -> R.string.clock_style_crazy_hours
        }
    )

    private fun showClockStylePicker() {
        var picker: OlDialog? = null
        picker = requireContext().createDialog(R.string.clock_style, R.string.close) { container ->
            val context = container.context
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )

                addView(
                    TextView(context).apply {
                        setTextAppearance(R.style.TextSmall)
                        setTextColor(context.getColorFromAttr(R.attr.primaryColor))
                        alpha = 0.62f
                        includeFontPadding = false
                        setPadding(0, 16.dpToPx(), 0, 14.dpToPx())
                        text = getString(R.string.clock_picker_hint)
                    },
                )

                ClockStyle.entries.chunked(2).forEachIndexed { rowIndex, rowStyles ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            topMargin = if (rowIndex == 0) 0 else 10.dpToPx()
                        }
                    }
                    rowStyles.forEachIndexed { columnIndex, style ->
                        row.addView(
                            buildClockStyleCard(style) {
                                prefs.clockStyle = style.value
                                populateClockSettings()
                                picker?.dismiss()
                                if (style == ClockStyle.WRIST && !notificationAccessEnabled()) {
                                    binding.root.postDelayed({ showMediaAccessDialog() }, 220L)
                                }
                            },
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (columnIndex > 0) marginStart = 10.dpToPx()
                            },
                        )
                    }
                    if (rowStyles.size == 1) {
                        row.addView(
                            View(context),
                            LinearLayout.LayoutParams(0, 1, 1f).apply {
                                marginStart = 10.dpToPx()
                            },
                        )
                    }
                    addView(row)
                }
            }
        }
        picker.showRespectingStatusBar()
    }

    private fun buildClockStyleCard(style: ClockStyle, onSelected: () -> Unit): LinearLayout {
        val context = requireContext()
        val selected = ClockStyle.from(prefs.clockStyle) == style
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(10.dpToPx(), 10.dpToPx(), 10.dpToPx(), 10.dpToPx())
            background = clockStyleCardBackground(selected)
            isClickable = true
            isFocusable = true
            contentDescription = clockStyleLabel(style) + if (selected) ", selected" else ""
            setOnClickListener { onSelected() }
        }

        val preview = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                88.dpToPx(),
            )
        }
        val typeface = ClockFonts.typeface(context, prefs.clockFont, prefs.boldFont)
        val accent = ClockAccents.find(prefs.clockAccent).color
            ?: context.getColorFromAttr(R.attr.primaryColor)

        if (style == ClockStyle.DIGITAL) {
            preview.addView(
                TextView(context).apply {
                    text = clockStylePreviewTime()
                    setTextColor(accent)
                    this.typeface = typeface
                    textSize = 23f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    isSingleLine = true
                },
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        } else {
            preview.addView(
                AxxClockView(context).apply {
                    mode = clockStylePreviewMode(style)
                    clockTypeface = typeface
                    accentColor = accent
                    gravityEnabled = false
                    showSeconds = prefs.showSeconds
                    sizeScale = 0.92f
                    isClickable = false
                    isFocusable = false
                    previewMode = true
                },
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        val label = TextView(context).apply {
            text = clockStyleLabel(style)
            setTextAppearance(R.style.TextSmallBold)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(0, 9.dpToPx(), 0, 0)
        }

        card.addView(preview)
        card.addView(label)
        return card
    }

    private fun clockStyleCardBackground(selected: Boolean): GradientDrawable {
        val context = requireContext()
        val primary = context.getColorFromAttr(R.attr.primaryColor)
        val secondary = context.getColorFromAttr(R.attr.primaryColorTrans50)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16.dpToPx().toFloat()
            setColor(context.getColorFromAttr(R.attr.primaryColorInverseTrans90))
            setStroke(if (selected) 2.dpToPx() else 1.dpToPx(), if (selected) primary else secondary)
        }
    }

    private fun clockStylePreviewMode(style: ClockStyle): AxxClockView.Mode = when (style) {
        ClockStyle.ANALOG -> AxxClockView.Mode.ANALOG
        ClockStyle.SPINNING -> AxxClockView.Mode.SPINNING
        ClockStyle.CASINO -> AxxClockView.Mode.CASINO
        ClockStyle.ROUND -> AxxClockView.Mode.ROUND
        ClockStyle.RAIL -> AxxClockView.Mode.RAIL
        ClockStyle.ROMAN -> AxxClockView.Mode.ROMAN
        ClockStyle.ASTRAL -> AxxClockView.Mode.ASTRAL
        ClockStyle.VFD -> AxxClockView.Mode.VFD
        ClockStyle.MAGIC -> AxxClockView.Mode.MAGIC
        ClockStyle.ECLIPSE -> AxxClockView.Mode.ECLIPSE
        ClockStyle.WRIST -> AxxClockView.Mode.WRIST
        ClockStyle.CUSHION -> AxxClockView.Mode.CUSHION
        ClockStyle.FANGS -> AxxClockView.Mode.FANGS
        ClockStyle.CRAZY_HOURS -> AxxClockView.Mode.CRAZY_HOURS
        ClockStyle.DIGITAL, ClockStyle.LATE -> AxxClockView.Mode.LATE
    }

    private fun clockStylePreviewTime(): String {
        val is24 = DateFormat.is24HourFormat(requireContext())
        val seconds = prefs.showSeconds
        val pattern = when {
            is24 && seconds -> "HH:mm:ss"
            is24 -> "HH:mm"
            seconds -> "h:mm:ss"
            else -> "h:mm"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    private fun notificationAccessEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            requireContext().contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        return enabled.split(':').any { it.contains(requireContext().packageName) }
    }

    private fun showMediaAccessDialog() {
        if (!isAdded) return
        requireContext().createDialog(
            R.string.media_access_title,
            R.string.open_settings,
            message = R.string.media_access_message,
            onAction = {
                runCatching {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            },
        ).showRespectingStatusBar()
    }

    private fun showClockFontMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                ClockFonts.all.forEachIndexed { index, font ->
                    menu.add(Menu.NONE, CLOCK_FONT_MENU_BASE + index, index, font.label).apply {
                        isCheckable = true
                        isChecked = prefs.clockFont == font.key
                    }
                }
            }
        ) { item ->
            val font = ClockFonts.all.getOrNull(item.itemId - CLOCK_FONT_MENU_BASE) ?: return@showPopupMenu
            prefs.clockFont = font.key
            populateClockSettings()
        }
    }

    private fun showClockAccentMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                ClockAccents.all.forEachIndexed { index, accent ->
                    menu.add(Menu.NONE, CLOCK_ACCENT_MENU_BASE + index, index, accent.label).apply {
                        isCheckable = true
                        isChecked = prefs.clockAccent == accent.key
                    }
                }
            }
        ) { item ->
            val accent = ClockAccents.all.getOrNull(item.itemId - CLOCK_ACCENT_MENU_BASE) ?: return@showPopupMenu
            prefs.clockAccent = accent.key
            populateClockSettings()
        }
    }

    private fun showLateQuoteMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                menu.add(Menu.NONE, LATE_QUOTE_MENU_BASE, 0, getString(R.string.late_quote_auto)).apply {
                    isCheckable = true
                    isChecked = prefs.lateQuote.isBlank()
                }
                LateQuotes.presets.forEachIndexed { index, preset ->
                    menu.add(Menu.NONE, LATE_QUOTE_MENU_BASE + 1 + index, index + 1, preset.second).apply {
                        isCheckable = true
                        isChecked = prefs.lateQuote == preset.first
                    }
                }
                menu.add(
                    Menu.NONE,
                    LATE_QUOTE_CUSTOM,
                    LateQuotes.presets.size + 1,
                    getString(R.string.late_quote_custom)
                )
            }
        ) { item ->
            when (item.itemId) {
                LATE_QUOTE_MENU_BASE -> {
                    prefs.lateQuote = LateQuotes.AUTO
                    populateClockSettings()
                }
                LATE_QUOTE_CUSTOM -> showCustomQuoteDialog()
                else -> {
                    val preset = LateQuotes.presets.getOrNull(item.itemId - LATE_QUOTE_MENU_BASE - 1)
                        ?: return@showPopupMenu
                    prefs.lateQuote = preset.first
                    populateClockSettings()
                }
            }
        }
    }

    private var pendingClockScale = -1f

    private fun showClockSizeDialog() {
        var stepper: DialogClockSizeBinding? = null
        val dialog = requireContext().createDialog(R.string.clock_size, R.string.okay) { container ->
            DialogClockSizeBinding.inflate(layoutInflater, container, false).also { stepper = it }.root
        }
        val current = if (pendingClockScale > 0) pendingClockScale else prefs.clockScale
        stepper?.apply {
            clockSizeCurrent.text = formatScale(current)
            clockSizeMinus.setOnClickListener { adjustClockScale(-0.1f, this) }
            clockSizePlus.setOnClickListener { adjustClockScale(0.1f, this) }
        }
        dialog.setOnDismissListener { applyClockScale() }
        showDialog(dialog)
    }

    private fun adjustClockScale(delta: Float, dialogBinding: DialogClockSizeBinding) {
        val current = if (pendingClockScale > 0) pendingClockScale else prefs.clockScale
        val newScale = Math.round((current + delta) * 10f) / 10f
        val clamped = newScale.coerceIn(0.6f, 2.0f)
        if (clamped == current) return
        pendingClockScale = clamped
        val formatted = formatScale(clamped)
        binding.clockSizeValue.text = formatted
        dialogBinding.clockSizeCurrent.text = formatted
    }

    private fun applyClockScale() {
        val scale = pendingClockScale
        pendingClockScale = -1f
        if (scale < 0 || prefs.clockScale == scale) return
        prefs.clockScale = scale
        populateClockSettings()
    }

    private fun toggleLateGravity() {
        prefs.lateGravity = !prefs.lateGravity
        populateClockSettings()
    }

    private fun toggleShowSeconds() {
        prefs.showSeconds = !prefs.showSeconds
        populateClockSettings()
    }

    private fun showCustomQuoteDialog() {
        var input: DialogClockQuoteBinding? = null
        val dialog = requireContext().createDialog(
            title = R.string.late_quote,
            action = R.string.okay,
            neutral = R.string.reset,
            onNeutral = {
                prefs.lateQuote = LateQuotes.AUTO
                populateClockSettings()
            },
            onAction = {
                prefs.lateQuote = input?.quoteInput?.text?.toString()?.trim().orEmpty()
                populateClockSettings()
            },
        ) { container ->
            DialogClockQuoteBinding.inflate(layoutInflater, container, false).also { input = it }.root
        }
        input?.quoteInput?.setText(prefs.lateQuote)
        input?.quoteInput?.setSelection(input?.quoteInput?.text?.length ?: 0)
        showDialog(dialog)
    }

    private fun showHiddenApps() {
        if (prefs.hiddenApps.isEmpty()) {
            requireContext().showToast(getString(R.string.no_hidden_apps))
            return
        }
        viewModel.getHiddenApps()
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to Constants.FLAG_HIDDEN_APPS)
        )
    }

    private fun checkAdminPermission() {
        val isAdmin: Boolean = deviceManager.isAdminActive(componentName)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            prefs.lockModeOn = isAdmin
    }

    private fun openAccessibilityService() {
        // prefs.lockModeOn = true
        populateLockSettings()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun toggleLockMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!prefs.lockModeOn && !isAccessServiceEnabled(requireContext())) {
                showAccessibilityDialog()
                return
            }
            prefs.lockModeOn = !prefs.lockModeOn
        } else {
            val isAdmin: Boolean = deviceManager.isAdminActive(componentName)
            if (isAdmin) {
                removeActiveAdmin("Admin permission removed.")
                prefs.lockModeOn = false
            } else {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
                intent.putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    getString(R.string.admin_permission_message)
                )
                requireActivity().startActivityForResult(intent, Constants.REQUEST_CODE_ENABLE_ADMIN)
            }
        }
        populateLockSettings()
    }

    private fun removeActiveAdmin(toastMessage: String? = null) {
        try {
            deviceManager.removeActiveAdmin(componentName) // for backward compatibility
            requireContext().showToast(toastMessage)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun removeWallpaper() {
        if (requireContext().isEinkDisplay()) {
            prefs.appTheme = AppCompatDelegate.MODE_NIGHT_NO
            setPlainWallpaper(requireContext(), android.R.color.white)
        } else {
            prefs.appTheme = AppCompatDelegate.MODE_NIGHT_YES
            setPlainWallpaper(requireContext(), android.R.color.black)
        }
        if (!prefs.dailyWallpaper) return
        prefs.dailyWallpaper = false
        populateWallpaperText()
        viewModel.cancelWallpaperWorker()
    }

    private fun toggleDailyWallpaperUpdate() {
        if (prefs.dailyWallpaper.not() && prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES && viewModel.isOlauncherDefault.value == false) {
            requireContext().showToast(R.string.set_as_default_launcher_first)
            return
        }
        prefs.dailyWallpaper = !prefs.dailyWallpaper
        populateWallpaperText()
        populateBlackBackground()
        (activity as? MainActivity)?.applyLauncherBackground()
        if (prefs.dailyWallpaper) {
            viewModel.setWallpaperWorker()
            showWallpaperToasts()
        } else viewModel.cancelWallpaperWorker()
    }

    private fun toggleBlackBackground() {
        if (prefs.dailyWallpaper) {
            requireContext().showToast(getString(R.string.turn_off_daily_wallpaper))
            return
        }
        prefs.blackBackground = !prefs.blackBackground
        populateBlackBackground()
        (activity as? MainActivity)?.applyLauncherBackground()
    }

    private fun populateBlackBackground() {
        val on = prefs.blackBackground && !prefs.dailyWallpaper
        binding.blackBackground.text = getString(if (on) R.string.on else R.string.off)
    }

    private fun toggleBagIntro() {
        prefs.bagIntro = !prefs.bagIntro
        populateBagIntro()
    }

    private fun populateBagIntro() {
        binding.bagIntro.text = getString(if (prefs.bagIntro) R.string.on else R.string.off)
    }

    private fun showWallpaperToasts() {
        if (isOlauncherDefault(requireContext()))
            requireContext().showToast(getString(R.string.your_wallpaper_will_update_shortly))
        else
            requireContext().showToast(getString(R.string.olauncher_is_not_default_launcher), Toast.LENGTH_LONG)
    }

    private fun updateHomeAppsNum(num: Int) {
        binding.homeAppsNum.text = num.toString()
        prefs.homeAppsNum = num
        viewModel.refreshHome(true)
    }

    private var pendingTextSizeScale: Float = -1f

    private fun pendingOrCurrentTextSizeScale(): Float =
        if (pendingTextSizeScale > 0) pendingTextSizeScale else prefs.textSizeScale

    private fun formatScale(scale: Float): String = String.format("%.1f", scale)

    private fun adjustTextSizePreview(delta: Float, dialogBinding: DialogTextSizeBinding) {
        val maxScale = if (isTablet(requireContext())) 2.0f else 1.5f
        val current = pendingOrCurrentTextSizeScale()
        val newScale = Math.round((current + delta) * 10f) / 10f
        val clamped = newScale.coerceIn(0.5f, maxScale)
        if (clamped == current) return
        pendingTextSizeScale = clamped
        val formatted = formatScale(clamped)
        binding.textSizeValue.text = formatted
        dialogBinding.textSizeCurrent.text = formatted
    }

    private fun applyTextSizeScale() {
        if (pendingTextSizeScale < 0 || prefs.textSizeScale == pendingTextSizeScale) {
            pendingTextSizeScale = -1f
            return
        }
        prefs.textSizeScale = pendingTextSizeScale
        pendingTextSizeScale = -1f
        val activity = activity ?: return
        if (activity.isChangingConfigurations.not())
            activity.recreate()
    }

    private fun toggleKeyboardText() {
        if (prefs.autoShowKeyboard && prefs.keyboardMessageShown.not()) {
            viewModel.showDialog.postValue(Constants.Dialog.KEYBOARD)
            prefs.keyboardMessageShown = true
        } else {
            prefs.autoShowKeyboard = !prefs.autoShowKeyboard
            populateKeyboardText()
        }
    }

    private fun updateTheme(appTheme: Int) {
        if (AppCompatDelegate.getDefaultNightMode() == appTheme) return
        if (prefs.dailyWallpaper) applyTheme(appTheme)
        else showThemeWallpaperDialog(appTheme)
    }

    private fun applyTheme(appTheme: Int) {
        prefs.appTheme = appTheme
        populateAppThemeText(appTheme)
        setAppTheme(appTheme)
    }

    // Daily wallpaper off: keep the user's own wallpaper, or switch to a plain one matching the theme.
    // Closing the dialog (X or back) cancels the theme change.
    private fun showThemeWallpaperDialog(appTheme: Int) {
        val dark = when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> Resources.getSystem().configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val color = if (dark) android.R.color.black else android.R.color.white
        showDialog(
            requireContext().createDialog(
                title = R.string.wallpaper,
                action = if (dark) R.string.black else R.string.white,
                message = R.string.theme_wallpaper_message,
                neutral = R.string.keep_current,
                onNeutral = { applyTheme(appTheme) },
                onAction = {
                    setPlainWallpaper(requireContext(), color)
                    applyTheme(appTheme)
                },
            )
        )
    }

    private fun setAppTheme(theme: Int) {
        if (AppCompatDelegate.getDefaultNightMode() == theme) return
        if (prefs.dailyWallpaper) {
            setPlainWallpaper(theme)
            viewModel.setWallpaperWorker()
        }
        requireActivity().recreate()
    }

    private fun setPlainWallpaper(appTheme: Int) {
        when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> setPlainWallpaper(requireContext(), android.R.color.black)
            AppCompatDelegate.MODE_NIGHT_NO -> setPlainWallpaper(requireContext(), android.R.color.white)
            else -> {
                if (requireContext().isDarkThemeOn())
                    setPlainWallpaper(requireContext(), android.R.color.black)
                else setPlainWallpaper(requireContext(), android.R.color.white)
            }
        }
    }

    private fun populateAppThemeText(appTheme: Int = prefs.appTheme) {
        when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> binding.appThemeText.text = getString(R.string.dark)
            AppCompatDelegate.MODE_NIGHT_NO -> binding.appThemeText.text = getString(R.string.light)
            else -> binding.appThemeText.text = getString(R.string.system_default)
        }
    }

    private fun populateTextSize() {
        binding.textSizeValue.text = formatScale(prefs.textSizeScale)
    }

    private fun toggleBoldFont() {
        prefs.boldFont = !prefs.boldFont
        populateBoldFont()
        requireActivity().recreate()
    }

    private fun populateBoldFont() {
        binding.boldFont.text = getString(if (prefs.boldFont) R.string.on else R.string.off)
    }

    private fun populateScreenTimeOnOff() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (requireContext().appUsagePermissionGranted()) binding.screenTimeOnOff.text = getString(R.string.on)
            else binding.screenTimeOnOff.text = getString(R.string.off)
        } else binding.screenTimeLayout.visibility = View.GONE
    }

    private fun populateKeyboardText() {
        if (prefs.autoShowKeyboard) binding.autoShowKeyboard.text = getString(R.string.on)
        else binding.autoShowKeyboard.text = getString(R.string.off)
    }

    private fun populateWallpaperText() {
        if (prefs.dailyWallpaper) binding.dailyWallpaper.text = getString(R.string.on)
        else binding.dailyWallpaper.text = getString(R.string.off)
    }

    private fun updateHomeBottomAlignment() {
        if (viewModel.isOlauncherDefault.value != true) {
            requireContext().showToast(getString(R.string.please_set_olauncher_as_default_first), Toast.LENGTH_LONG)
            return
        }
        prefs.homeBottomAlignment = !prefs.homeBottomAlignment
        populateAlignment()
        viewModel.updateHomeAlignment(prefs.homeAlignment)
    }

    private fun populateAlignment() {
        when (prefs.homeAlignment) {
            Gravity.START -> binding.alignment.text = getString(R.string.left)
            Gravity.CENTER -> binding.alignment.text = getString(R.string.center)
            Gravity.END -> binding.alignment.text = getString(R.string.right)
        }
    }

    // Home button for recents feature disabled
    // private fun toggleHomeButtonRecents() {
    //     if (!prefs.homeButtonShowRecents && !isAccessServiceEnabled(requireContext())) {
    //         showAccessibilityDialog()
    //         return
    //     }
    //     prefs.homeButtonShowRecents = !prefs.homeButtonShowRecents
    //     populateHomeButtonRecents()
    // }

    // private fun populateHomeButtonRecents() {
    //     binding.homeButtonRecents.text = getString(
    //         if (prefs.homeButtonShowRecents && isAccessServiceEnabled(requireContext())) R.string.on
    //         else R.string.off
    //     )
    // }

    private fun populateLockSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            binding.toggleLock.text = getString(
                if (prefs.lockModeOn && isAccessServiceEnabled(requireContext())) R.string.on
                else R.string.off
            )
        } else {
            binding.toggleLock.text = getString(
                if (prefs.lockModeOn) R.string.on
                else R.string.off
            )
        }
    }

    private fun populateSwipeApps() {
        binding.swipeLeftApp.text = prefs.appNameSwipeLeft
        binding.swipeRightApp.text = prefs.appNameSwipeRight
        if (!prefs.swipeLeftEnabled)
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
        if (!prefs.swipeRightEnabled)
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
    }

//    private fun populateDigitalWellbeing() {
//        binding.digitalWellbeing.isVisible = requireContext().isPackageInstalled(Constants.DIGITAL_WELLBEING_PACKAGE_NAME).not()
//                && requireContext().isPackageInstalled(Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME).not()
//                && prefs.hideDigitalWellbeing.not()
//    }

    private fun showAppListIfEnabled(flag: Int) {
        if ((flag == Constants.FLAG_SET_SWIPE_LEFT_APP) and !prefs.swipeLeftEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        if ((flag == Constants.FLAG_SET_SWIPE_RIGHT_APP) and !prefs.swipeRightEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        viewModel.getAppList(true)
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to flag)
        )
    }

    private fun populateActionHints() {
        if (prefs.aboutClicked.not())
            binding.aboutOlauncher.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_info, 0)
        if (viewModel.isOlauncherDefault.value != true) return
        if (prefs.rateClicked.not() && prefs.toShowHintCounter > Constants.HINT_RATE_US && prefs.toShowHintCounter < Constants.HINT_RATE_US + 100)
            binding.rate.setCompoundDrawablesWithIntrinsicBounds(0, android.R.drawable.arrow_down_float, 0, 0)
    }

    override fun onDestroyView() {
        // Dismissing the text size dialog applies any pending scale via its dismiss listener
        dialog?.dismiss()
        dialog = null
        applyTextSizeScale()
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        viewModel.checkForMessages.call()
        super.onDestroy()
    }
}
