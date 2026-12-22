package app.olauncher.ui

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Menu
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.ClockAccents
import app.olauncher.data.ClockFonts
import app.olauncher.data.ClockStyle
import app.olauncher.data.Constants
import app.olauncher.data.FolderApp
import app.olauncher.data.HomeFolder
import app.olauncher.data.HomeStyle
import app.olauncher.data.LateQuotes
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.createDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getChangedAppTheme
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.isPackageInstalled
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.openDialerApp
import app.olauncher.helper.setPlainWallpaperByTheme
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.showToast
import app.olauncher.listener.OnSwipeTouchListener
import app.olauncher.listener.ViewSwipeTouchListener
import app.olauncher.ui.clock.AxxClockView
import app.olauncher.ui.coded.CodedHomeBridge
import app.olauncher.ui.coded.CodedHomeController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var codedHomeController: CodedHomeController? = null

    private var folderOpen = false
    private val folderBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeFolder()
    }

    private val folderRevealRunnable = Runnable {
        val b = _binding ?: return@Runnable
        if (!folderOpen) return@Runnable
        b.folderOverlay.visibility = View.VISIBLE
        b.folderOverlay.alpha = 1f
        b.folderOverlay.post {
            if (_binding == null || !folderOpen) return@post
            val card = b.folderCard
            card.pivotX = card.width / 2f
            card.pivotY = card.height / 2f
            card.scaleX = 0.86f
            card.scaleY = 0.86f
            card.alpha = 0f
            card.translationY = 26.dpToPx().toFloat()
            card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .translationY(0f)
                .setDuration(300)
                .setInterpolator(OvershootInterpolator(1.05f))
                .start()
            animateFolderLabels()
        }
    }

    private val quoteHandler = Handler(Looper.getMainLooper())
    private var quoteIndex = 0
    private val quoteTicker = object : Runnable {
        override fun run() {
            if (_binding == null || !isAdded) return
            showNextQuote()
            quoteHandler.postDelayed(this, 12_000L)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        initObservers()
        setHomeAlignment(prefs.homeAlignment)
        initSwipeTouchListener()
        initClickListeners()
        binding.folderOverlay.setOnClickListener { closeFolder() }
        binding.folderCard.setOnClickListener { }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, folderBackCallback)
    }

    override fun onResume() {
        super.onResume()
        populateHomeScreen(false)
        codedHomeController?.resume()
        codedHomeController?.reloadIfChanged()
        viewModel.isOlauncherDefault()
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
    }



    fun showBagIntroOnUnlock() {
        if (!prefs.bagIntro) return
        closeFolder(immediate = true)
        binding.bagIntro.showIntro()
    }

    override fun onPause() {
        quoteHandler.removeCallbacks(quoteTicker)
        codedHomeController?.pause()
        closeFolder(immediate = true)
        super.onPause()
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.lock -> {}
            // Home button for recents feature disabled
            // R.id.recents -> {}
            R.id.clock, R.id.axxClock -> openClockApp()
            R.id.date -> openCalendarApp()
            R.id.setDefaultLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()

            else -> {
                try { // Launch app
                    val appLocation = view.tag.toString().toInt()
                    homeAppClicked(appLocation)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun openClockApp() {
        if (prefs.clockAppPackage.isBlank())
            openAlarmApp(requireContext())
        else
            launchApp(
                "Clock",
                prefs.clockAppPackage,
                prefs.clockAppClassName,
                prefs.clockAppUser
            )
    }

    private fun openCalendarApp() {
        if (prefs.calendarAppPackage.isBlank())
            openCalendar(requireContext())
        else
            launchApp(
                "Calendar",
                prefs.calendarAppPackage,
                prefs.calendarAppClassName,
                prefs.calendarAppUser
            )
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.homeApp1 -> showHomeSlotMenu(view, 1)
            R.id.homeApp2 -> showHomeSlotMenu(view, 2)
            R.id.homeApp3 -> showHomeSlotMenu(view, 3)
            R.id.homeApp4 -> showHomeSlotMenu(view, 4)
            R.id.homeApp5 -> showHomeSlotMenu(view, 5)
            R.id.homeApp6 -> showHomeSlotMenu(view, 6)
            R.id.homeApp7 -> showHomeSlotMenu(view, 7)
            R.id.homeApp8 -> showHomeSlotMenu(view, 8)
            R.id.clock, R.id.axxClock -> {
                if (view.id == R.id.axxClock && ClockStyle.from(prefs.clockStyle) == ClockStyle.CASINO) {
                    binding.axxClock.spinRoulette()
                    return true
                }
                showAppList(Constants.FLAG_SET_CLOCK_APP)
                prefs.clockAppPackage = ""
                prefs.clockAppClassName = ""
                prefs.clockAppUser = ""
            }

            R.id.date -> {
                showAppList(Constants.FLAG_SET_CALENDAR_APP)
                prefs.calendarAppPackage = ""
                prefs.calendarAppClassName = ""
                prefs.calendarAppUser = ""
            }

            R.id.tvScreenTime -> {
                showAppList(Constants.FLAG_SET_SCREEN_TIME_APP)
                prefs.screenTimeAppPackage = ""
                prefs.screenTimeAppClassName = ""
                prefs.screenTimeAppUser = ""
            }

            R.id.setDefaultLauncher -> {
                prefs.hideSetDefaultLauncher = true
                binding.setDefaultLauncher.visibility = View.GONE
                if (viewModel.isOlauncherDefault.value != true) {
                    requireContext().showToast(R.string.set_as_default_launcher)
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                }
            }
        }
        return true
    }


    private fun showHomeSlotMenu(anchor: View, slot: Int) {
        val folder = prefs.getFolder(slot)
        anchor.showPopupMenu(configure = { menu ->
            if (folder == null) {
                menu.add(Menu.NONE, SLOT_SET_APP, 0, R.string.folder_set_app)
                menu.add(Menu.NONE, SLOT_NEW_FOLDER, 1, R.string.folder_new)
            } else {
                menu.add(Menu.NONE, SLOT_OPEN_FOLDER, 0, R.string.folder_open)
                menu.add(Menu.NONE, SLOT_EDIT_FOLDER, 1, R.string.folder_edit_apps)
                menu.add(Menu.NONE, SLOT_RENAME_FOLDER, 2, R.string.folder_rename)
                menu.add(Menu.NONE, SLOT_DELETE_FOLDER, 3, R.string.folder_delete)
            }
        }) { item ->
            when (item.itemId) {
                SLOT_SET_APP -> showAppList(homeAppFlag(slot), prefs.getAppName(slot).isNotEmpty(), true)
                SLOT_NEW_FOLDER -> showFolderAppPicker(slot, null)
                SLOT_OPEN_FOLDER -> prefs.getFolder(slot)?.let { openFolder(it) }
                SLOT_EDIT_FOLDER -> prefs.getFolder(slot)?.let { showFolderAppPicker(slot, it) }
                SLOT_RENAME_FOLDER -> prefs.getFolder(slot)?.let { showFolderRenameDialog(slot, it) }
                SLOT_DELETE_FOLDER -> confirmDeleteFolder(slot)
            }
        }
    }

    private fun homeAppFlag(slot: Int): Int = when (slot) {
        1 -> Constants.FLAG_SET_HOME_APP_1
        2 -> Constants.FLAG_SET_HOME_APP_2
        3 -> Constants.FLAG_SET_HOME_APP_3
        4 -> Constants.FLAG_SET_HOME_APP_4
        5 -> Constants.FLAG_SET_HOME_APP_5
        6 -> Constants.FLAG_SET_HOME_APP_6
        7 -> Constants.FLAG_SET_HOME_APP_7
        else -> Constants.FLAG_SET_HOME_APP_8
    }

    private fun loadAppListForFolder(onReady: (List<AppModel>) -> Unit) {
        val cached = viewModel.appList.value
        if (cached != null) {
            onReady(cached)
            return
        }
        viewModel.getAppList()
        val observer = object : Observer<List<AppModel>?> {
            override fun onChanged(value: List<AppModel>?) {
                if (value == null) return
                viewModel.appList.removeObserver(this)
                onReady(value)
            }
        }
        viewModel.appList.observe(viewLifecycleOwner, observer)
    }

    private fun showFolderAppPicker(slot: Int, folder: HomeFolder?) {
        loadAppListForFolder { models ->
            if (_binding == null) return@loadAppListForFolder
            val selectable = models.filter { it is AppModel.App || it is AppModel.PinnedShortcut }
            if (selectable.isEmpty()) {
                requireContext().showToast(R.string.folder_empty)
                return@loadAppListForFolder
            }

            val selected = folder?.apps?.map { it.identity }?.toMutableSet() ?: mutableSetOf()
            if (folder == null) {
                existingFolderApp(slot)?.let { selected.add(it.identity) }
            }

            val density = resources.displayMetrics.density
            val content = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, (8 * density).toInt(), 0, 0)
            }

            selectable.forEach { model ->
                val identity = model.folderIdentity()
                val label = model.appLabel
                val check = AppCompatCheckBox(requireContext()).apply {
                    text = label
                    isChecked = identity in selected
                    setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setPadding((8 * density).toInt(), (7 * density).toInt(), (8 * density).toInt(), (7 * density).toInt())
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    buttonTintList = ColorStateList.valueOf(
                        requireContext().getColorFromAttr(R.attr.primaryColor)
                    )
                }
                check.setOnCheckedChangeListener { button, checked ->
                    if (checked) {
                        if (selected.size >= MAX_FOLDER_APPS) {
                            button.isChecked = false
                            requireContext().showToast(R.string.folder_max_apps)
                        } else {
                            selected.add(identity)
                        }
                    } else {
                        selected.remove(identity)
                    }
                }
                content.addView(
                    check,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                )
            }

            val dialog = requireContext().createDialog(
                title = R.string.folder_select_apps,
                action = R.string.folder_save,
                content = { content },
            )
            dialog.showRespectingStatusBar()
            dialog.findViewById<TextView>(R.id.tvAction)?.setOnClickListener {
                if (selected.isEmpty()) {
                    requireContext().showToast(R.string.folder_empty)
                    return@setOnClickListener
                }
                val apps = selectable
                    .filter { it.folderIdentity() in selected }
                    .mapNotNull { it.toFolderApp() }
                dialog.dismiss()
                showFolderNameDialog(slot, folder?.name, apps, openAfterSave = true)
            }
        }
    }

    private fun showFolderRenameDialog(slot: Int, folder: HomeFolder) {
        showFolderNameDialog(slot, folder.name, folder.apps, openAfterSave = false)
    }

    private fun showFolderNameDialog(
        slot: Int,
        existingName: String?,
        apps: List<FolderApp>,
        openAfterSave: Boolean,
    ) {
        if (apps.isEmpty()) {
            requireContext().showToast(R.string.folder_empty)
            return
        }
        val input = android.widget.EditText(requireContext()).apply {
            setText(existingName ?: getString(R.string.folder_default_name))
            hint = getString(R.string.folder_name_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            setHintTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            setPadding(4.dpToPx(), 6.dpToPx(), 4.dpToPx(), 6.dpToPx())
        }
        val dialog = requireContext().createDialog(
            title = if (existingName.isNullOrBlank()) R.string.folder_new else R.string.folder_rename,
            action = R.string.folder_save,
            content = { parent ->
                input.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                input
            },
        )
        dialog.showRespectingStatusBar()
        dialog.findViewById<TextView>(R.id.tvAction)?.setOnClickListener {
            val name = input.text.toString().trim().ifBlank { getString(R.string.folder_default_name) }
            prefs.setFolder(slot, HomeFolder(name, apps))
            dialog.dismiss()
            populateHomeScreen(false)
            if (openAfterSave) openFolder(HomeFolder(name, apps))
        }
        input.requestFocus()
    }

    private fun confirmDeleteFolder(slot: Int) {
        val folder = prefs.getFolder(slot) ?: return
        val dialog = requireContext().createDialog(
            title = R.string.folder_delete,
            action = R.string.remove,
            message = R.string.folder_delete_confirm,
            neutral = R.string.cancel,
            onAction = {
                prefs.clearFolder(slot)
                closeFolder(immediate = true)
                populateHomeScreen(false)
            },
        )
        dialog.showRespectingStatusBar()
    }

    private fun existingFolderApp(slot: Int): FolderApp? {
        val packageName = prefs.getAppPackage(slot)
        if (packageName.isBlank()) return null
        return FolderApp(
            label = prefs.getAppName(slot),
            packageName = packageName,
            activityClassName = prefs.getAppActivityClassName(slot),
            user = prefs.getAppUser(slot),
            isShortcut = prefs.getIsShortcut(slot),
            shortcutId = prefs.getShortcutId(slot),
        )
    }

    private fun AppModel.folderIdentity(): String = when (this) {
        is AppModel.App -> "a:$appPackage|$user"
        is AppModel.PinnedShortcut -> "s:$appPackage|$shortcutId|$user"
        else -> ""
    }

    private fun AppModel.toFolderApp(): FolderApp? = when (this) {
        is AppModel.App -> FolderApp(
            label = appLabel,
            packageName = appPackage,
            activityClassName = activityClassName,
            user = user.toString(),
        )

        is AppModel.PinnedShortcut -> FolderApp(
            label = appLabel,
            packageName = appPackage,
            activityClassName = null,
            user = user.toString(),
            isShortcut = true,
            shortcutId = shortcutId,
        )

        else -> null
    }

    private fun renderFolder(folder: HomeFolder) {
        binding.folderTitle.text = folder.name
        binding.folderSubtitle.text = if (folder.apps.size == 1) {
            getString(R.string.folder_apps_count_one)
        } else {
            getString(R.string.folder_apps_count, folder.apps.size)
        }
        val folderTypeface = ClockFonts.typeface(requireContext(), prefs.clockFont, prefs.boldFont)
        val accent = requireContext().getColorFromAttr(R.attr.primaryColor)
        binding.folderTitle.typeface = folderTypeface
        binding.folderSubtitle.typeface = folderTypeface
        binding.folderGrid.removeAllViews()

        val rows = (folder.apps.size + 1) / 2
        for (rowIndex in 0 until rows) {
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = 1.dpToPx() }
            }
            for (column in 0..1) {
                val index = rowIndex * 2 + column
                val label = TextView(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    setTextColor(accent)
                    setPadding(8.dpToPx(), 10.dpToPx(), 8.dpToPx(), 10.dpToPx())
                    this.typeface = folderTypeface
                    letterSpacing = 0.04f
                    isAllCaps = true
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    isClickable = true
                    isFocusable = true
                }
                if (index < folder.apps.size) {
                    val app = folder.apps[index]
                    label.text = app.label
                    label.setOnClickListener { launchFolderApp(app) }
                } else {
                    label.visibility = View.INVISIBLE
                }
                row.addView(label)
            }
            binding.folderGrid.addView(row)
        }
    }

    private fun openFolder(folder: HomeFolder) {
        if (_binding == null) return
        folderOpen = true
        folderBackCallback.isEnabled = true
        renderFolder(folder)
        binding.folderOverlay.removeCallbacks(folderRevealRunnable)
        binding.folderOverlay.animate().cancel()
        binding.folderCard.animate().cancel()
        binding.folderOverlay.visibility = View.GONE
        binding.bagIntro.playOpen(700L)
        binding.folderOverlay.postDelayed(folderRevealRunnable, 150L)
    }

    private fun animateFolderLabels() {
        val labels = mutableListOf<View>()
        for (rowIndex in 0 until binding.folderGrid.childCount) {
            val row = binding.folderGrid.getChildAt(rowIndex) as? ViewGroup ?: continue
            for (index in 0 until row.childCount) {
                val child = row.getChildAt(index)
                if (child.visibility == View.VISIBLE) labels.add(child)
            }
        }
        labels.forEachIndexed { index, view ->
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = 10.dpToPx().toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(80L + index * 26L)
                .setDuration(220)
                .start()
        }
    }

    private fun closeFolder(immediate: Boolean = false) {
        if (!folderOpen || _binding == null) return
        folderOpen = false
        folderBackCallback.isEnabled = false
        binding.folderOverlay.removeCallbacks(folderRevealRunnable)
        binding.folderCard.animate().cancel()
        binding.bagIntro.cancel()
        if (immediate) {
            binding.folderOverlay.animate().cancel()
            binding.folderOverlay.visibility = View.GONE
            binding.folderOverlay.alpha = 1f
            return
        }
        binding.folderCard.animate()
            .scaleX(0.9f)
            .scaleY(0.9f)
            .alpha(0f)
            .translationY(18.dpToPx().toFloat())
            .setDuration(150)
            .start()
        binding.folderOverlay.animate().cancel()
        binding.folderOverlay.animate()
            .alpha(0f)
            .setDuration(190)
            .withEndAction {
                if (_binding != null && !folderOpen) binding.folderOverlay.visibility = View.GONE
            }
            .start()
    }

    private fun launchFolderApp(app: FolderApp) {
        closeFolder(immediate = true)
        val user = getUserHandleFromString(requireContext(), app.user)
        val model: AppModel = if (app.isShortcut) {
            AppModel.PinnedShortcut(
                appLabel = app.label,
                key = null,
                appPackage = app.packageName,
                shortcutId = app.shortcutId,
                isNew = false,
                user = user,
            )
        } else {
            AppModel.App(
                appLabel = app.label,
                key = null,
                appPackage = app.packageName,
                activityClassName = app.activityClassName,
                isNew = false,
                user = user,
            )
        }
        viewModel.selectedApp(model, Constants.FLAG_LAUNCH_APP)
    }

    companion object {
        private const val MAX_FOLDER_APPS = 8
        private const val SLOT_SET_APP = 101
        private const val SLOT_NEW_FOLDER = 102
        private const val SLOT_OPEN_FOLDER = 103
        private const val SLOT_EDIT_FOLDER = 104
        private const val SLOT_RENAME_FOLDER = 105
        private const val SLOT_DELETE_FOLDER = 106
    }

    private fun initObservers() {
        if (prefs.firstSettingsOpen) {
            binding.firstRunTips.visibility = View.VISIBLE
            binding.setDefaultLauncher.visibility = View.GONE
        } else binding.firstRunTips.visibility = View.GONE

        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen(it)
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            if (it != true) {
                if (prefs.dailyWallpaper && prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES) {
                    prefs.dailyWallpaper = false
                    viewModel.cancelWallpaperWorker()
                }
                prefs.homeBottomAlignment = false
                setHomeAlignment()
            }
            if (binding.firstRunTips.isVisible) return@Observer
            binding.setDefaultLauncher.isVisible = it.not() && prefs.hideSetDefaultLauncher.not()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }
        // Home button for recents feature disabled
        // viewModel.showRecentApps.observe(viewLifecycleOwner) {
        //     binding.recents.performClick()
        // }
    }

    private fun initSwipeTouchListener() {
        val context = requireContext()
        binding.mainLayout.setOnTouchListener(getSwipeGestureListener(context))
        binding.homeApp1.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp1))
        binding.homeApp2.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp2))
        binding.homeApp3.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp3))
        binding.homeApp4.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp4))
        binding.homeApp5.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp5))
        binding.homeApp6.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp6))
        binding.homeApp7.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp7))
        binding.homeApp8.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp8))
    }

    private fun initClickListeners() {
        binding.lock.setOnClickListener(this)
        // Home button for recents feature disabled
        // binding.recents.setOnClickListener(this)
        binding.clock.setOnClickListener(this)
        binding.axxClock.setOnClickListener(this)
        binding.bagIntro.onOpened = {
            binding.bagIntro.visibility = View.GONE
        }
        binding.date.setOnClickListener(this)
        binding.clock.setOnLongClickListener(this)
        binding.axxClock.setOnLongClickListener(this)
        binding.date.setOnLongClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)

        // These fire only on d-pad/keyboard events; touch is consumed by ViewSwipeTouchListener
        binding.homeApp1.setOnClickListener(this)
        binding.homeApp2.setOnClickListener(this)
        binding.homeApp3.setOnClickListener(this)
        binding.homeApp4.setOnClickListener(this)
        binding.homeApp5.setOnClickListener(this)
        binding.homeApp6.setOnClickListener(this)
        binding.homeApp7.setOnClickListener(this)
        binding.homeApp8.setOnClickListener(this)
        binding.homeApp1.setOnLongClickListener(this)
        binding.homeApp2.setOnLongClickListener(this)
        binding.homeApp3.setOnLongClickListener(this)
        binding.homeApp4.setOnLongClickListener(this)
        binding.homeApp5.setOnLongClickListener(this)
        binding.homeApp6.setOnLongClickListener(this)
        binding.homeApp7.setOnLongClickListener(this)
        binding.homeApp8.setOnLongClickListener(this)
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        val verticalGravity = if (prefs.homeBottomAlignment) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        binding.homeAppsLayout.gravity = horizontalGravity or verticalGravity
        binding.dateTimeLayout.gravity = horizontalGravity
        binding.homeApp1.gravity = horizontalGravity
        binding.homeApp2.gravity = horizontalGravity
        binding.homeApp3.gravity = horizontalGravity
        binding.homeApp4.gravity = horizontalGravity
        binding.homeApp5.gravity = horizontalGravity
        binding.homeApp6.gravity = horizontalGravity
        binding.homeApp7.gravity = horizontalGravity
        binding.homeApp8.gravity = horizontalGravity
    }

    private fun populateDateTime() {
        if (isCodedHome()) {
            binding.dateTimeLayout.isVisible = false
            stopQuoteTicker()
            return
        }
        val showBlock = prefs.dateTimeVisibility != Constants.DateTime.OFF
        val showTime = Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        val showDate = Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)
        val style = ClockStyle.from(prefs.clockStyle)
        val accent = clockColor()

        binding.dateTimeLayout.isVisible = showBlock
        binding.clock.isVisible = showTime && style == ClockStyle.DIGITAL
        binding.axxClock.isVisible = showTime && style != ClockStyle.DIGITAL
        binding.lateTagline.isVisible = showTime && style == ClockStyle.LATE
        binding.date.isVisible = showDate

        applyClockTypography(accent)
        if (style == ClockStyle.DIGITAL) configureDigitalClock()
        else configureCustomClock(style, accent)

        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        var dateText = dateFormat.format(Date())

        if (!prefs.showStatusBar) {
            val battery = (requireContext().getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery > 0)
                dateText = getString(R.string.day_battery, dateText, battery)
        }
        binding.date.text = dateText.replace(".,", ",")
        binding.date.setTextColor(accent)

        if (binding.lateTagline.isVisible) startQuoteTicker() else stopQuoteTicker()
    }

    private fun clockColor(): Int {
        val accent = ClockAccents.find(prefs.clockAccent)
        return accent.color ?: requireContext().getColorFromAttr(R.attr.primaryColor)
    }

    private fun applyClockTypography(accent: Int) {
        val typeface = ClockFonts.typeface(requireContext(), prefs.clockFont, prefs.boldFont)
        binding.clock.typeface = typeface
        binding.date.typeface = typeface
        binding.lateTagline.typeface = typeface
        binding.clock.setTextColor(accent)
        binding.date.setTextColor(accent)
        binding.lateTagline.setTextColor(accent)
        homeAppViews().forEach { it.typeface = typeface }
    }

    private fun homeAppViews(): Array<TextView> = arrayOf(
        binding.homeApp1,
        binding.homeApp2,
        binding.homeApp3,
        binding.homeApp4,
        binding.homeApp5,
        binding.homeApp6,
        binding.homeApp7,
        binding.homeApp8,
    )

    private fun configureDigitalClock() {
        val seconds = prefs.showSeconds
        binding.clock.format12Hour = if (seconds) "h:mm:ss" else "h:mm"
        binding.clock.format24Hour = if (seconds) "HH:mm:ss" else "HH:mm"
        val base = resources.getDimension(R.dimen.time_size)
        binding.clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, base * prefs.clockScale)
    }

    private fun configureCustomClock(style: ClockStyle, accent: Int) {
        val view = binding.axxClock
        view.mode = when (style) {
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
            else -> AxxClockView.Mode.LATE
        }
        view.clockTypeface = ClockFonts.typeface(requireContext(), prefs.clockFont, prefs.boldFont)
        view.accentColor = accent
        view.gravityEnabled = prefs.lateGravity
        view.showSeconds = prefs.showSeconds
        view.sizeScale = prefs.clockScale
        view.contentDescription = when (style) {
            ClockStyle.LATE -> getString(R.string.clock_desc_late)
            ClockStyle.SPINNING -> getString(R.string.clock_desc_spinning)
            ClockStyle.CASINO -> getString(R.string.clock_desc_casino)
            ClockStyle.ROUND -> getString(R.string.clock_desc_round)
            ClockStyle.RAIL -> getString(R.string.clock_desc_rail)
            ClockStyle.ROMAN -> getString(R.string.clock_desc_roman)
            ClockStyle.ASTRAL -> getString(R.string.clock_desc_astral)
            ClockStyle.VFD -> getString(R.string.clock_desc_vfd)
            ClockStyle.MAGIC -> getString(R.string.clock_desc_magic)
            ClockStyle.ECLIPSE -> getString(R.string.clock_desc_eclipse)
            ClockStyle.WRIST -> getString(R.string.clock_desc_wrist)
            ClockStyle.CUSHION -> getString(R.string.clock_desc_cushion)
            ClockStyle.FANGS -> getString(R.string.clock_desc_fangs)
            ClockStyle.CRAZY_HOURS -> getString(R.string.clock_desc_crazy_hours)
            else -> getString(R.string.clock_desc_analog)
        }
    }

    private fun startQuoteTicker() {
        quoteHandler.removeCallbacks(quoteTicker)
        if (ClockStyle.from(prefs.clockStyle) != ClockStyle.LATE) return
        quoteIndex = 0
        showNextQuote()
        quoteHandler.postDelayed(quoteTicker, 12_000L)
    }

    private fun stopQuoteTicker() {
        quoteHandler.removeCallbacks(quoteTicker)
    }

    private fun showNextQuote() {
        if (ClockStyle.from(prefs.clockStyle) != ClockStyle.LATE) return
        if (prefs.dateTimeVisibility != Constants.DateTime.ON) return
        if (_binding == null) return

        val custom = prefs.lateQuote
        val text = if (custom.isNotBlank()) {
            custom
        } else {
            val quotes = LateQuotes.rotation
            val value = quotes[quoteIndex % quotes.size]
            quoteIndex++
            value
        }

        if (binding.lateTagline.text.toString() == text) {
            binding.lateTagline.alpha = 0.85f
            return
        }

        binding.lateTagline.animate().cancel()
        binding.lateTagline.animate().alpha(0f).setDuration(160).withEndAction {
            if (_binding == null) return@withEndAction
            binding.lateTagline.text = text
            binding.lateTagline.animate().alpha(0.85f).setDuration(320).start()
        }.start()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        if (requireContext().appUsagePermissionGranted().not()) return

        viewModel.getTodaysScreenTime()
        binding.tvScreenTime.visibility = View.VISIBLE

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val horizontalMargin = if (isLandscape) 64.dpToPx() else 10.dpToPx()
        val marginTop = if (isLandscape) {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 36.dpToPx() else 56.dpToPx()
        } else {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 45.dpToPx() else 72.dpToPx()
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = marginTop
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
            gravity = if (prefs.homeAlignment == Gravity.END) Gravity.START else Gravity.END
        }
        binding.tvScreenTime.layoutParams = params
        binding.tvScreenTime.setPadding(10.dpToPx())
    }

    private fun isCodedHome(): Boolean = HomeStyle.from(prefs.homeStyle) == HomeStyle.CODED

    private fun showCodedHome() {
        closeFolder(immediate = true)
        binding.codedHome!!.isVisible = true
        binding.dateTimeLayout.isVisible = false
        binding.homeAppsLayout.isVisible = false
        binding.tvScreenTime.isVisible = false
        binding.firstRunTips.isVisible = false
        stopQuoteTicker()

        if (codedHomeController == null) {
            codedHomeController = CodedHomeController(
                requireContext(),
                binding.codedHome!!,
                object : CodedHomeBridge.Callbacks {
                    override fun openApps() {
                        showAppList(Constants.FLAG_LAUNCH_APP)
                    }

                    override fun openSettings() {
                        try {
                            findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                            viewModel.firstOpen(false)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    override fun lock() {
                        if (!prefs.lockModeOn) {
                            requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock))
                            return
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                            binding.lock.performClick()
                        else
                            lockPhone()
                    }
                },
            )
        }
    }

    private fun hideCodedHome() {
        codedHomeController?.pause()
        binding.codedHome!!.isVisible = false
        binding.homeAppsLayout.isVisible = true
        binding.firstRunTips.isVisible = prefs.firstSettingsOpen
    }

    private fun populateHomeScreen(appCountUpdated: Boolean) {
        if (isCodedHome()) {
            showCodedHome()
            return
        }
        hideCodedHome()
        if (appCountUpdated) hideHomeApps()
        populateDateTime()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            populateScreenTime()

        val homeAppsNum = prefs.homeAppsNum
        if (homeAppsNum == 0) return

        binding.homeApp1.visibility = View.VISIBLE
        populateHomeApp(1, binding.homeApp1)
        if (homeAppsNum == 1) return

        binding.homeApp2.visibility = View.VISIBLE
        populateHomeApp(2, binding.homeApp2)
        if (homeAppsNum == 2) return

        binding.homeApp3.visibility = View.VISIBLE
        populateHomeApp(3, binding.homeApp3)
        if (homeAppsNum == 3) return

        binding.homeApp4.visibility = View.VISIBLE
        populateHomeApp(4, binding.homeApp4)
        if (homeAppsNum == 4) return

        binding.homeApp5.visibility = View.VISIBLE
        populateHomeApp(5, binding.homeApp5)
        if (homeAppsNum == 5) return

        binding.homeApp6.visibility = View.VISIBLE
        populateHomeApp(6, binding.homeApp6)
        if (homeAppsNum == 6) return

        binding.homeApp7.visibility = View.VISIBLE
        populateHomeApp(7, binding.homeApp7)
        if (homeAppsNum == 7) return

        binding.homeApp8.visibility = View.VISIBLE
        populateHomeApp(8, binding.homeApp8)
    }

    private fun populateHomeApp(location: Int, textView: TextView) {
        val folder = prefs.getFolder(location)
        if (folder != null) {
            textView.text = getString(R.string.folder_label, folder.name, folder.apps.size)
            return
        }
        if (!setHomeAppText(
                textView,
                prefs.getAppName(location),
                prefs.getAppPackage(location),
                prefs.getAppUser(location),
                prefs.getIsShortcut(location),
                prefs.getShortcutId(location),
            )
        ) {
            prefs.clearHomeApp(location)
        }
    }

    private fun setHomeAppText(
        textView: TextView,
        appName: String,
        packageName: String,
        userString: String,
        isShortcut: Boolean,
        shortcutId: String?,
    ): Boolean {
        // Get user handle for the app/shortcut
        val userHandle = getUserHandleFromString(requireContext(), userString)

        // If it's a shortcut, verify it still exists
        if (isShortcut) {
            val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

            // Query for the specific shortcut
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }

            try {
                val shortcuts = launcherApps.getShortcuts(query, userHandle)
                // Check if our shortcut still exists
                if (shortcuts?.any { it.id == shortcutId } == true) {
                    textView.text = appName
                    return true
                }
                textView.text = ""
                return false
            } catch (e: Exception) {
                e.printStackTrace()
                textView.text = ""
                return false
            }
        }

        // Regular app check
        if (isPackageInstalled(requireContext(), packageName, userString)) {
            textView.text = appName
            return true
        }
        textView.text = ""
        return false
    }

    private fun hideHomeApps() {
        binding.homeApp1.visibility = View.GONE
        binding.homeApp2.visibility = View.GONE
        binding.homeApp3.visibility = View.GONE
        binding.homeApp4.visibility = View.GONE
        binding.homeApp5.visibility = View.GONE
        binding.homeApp6.visibility = View.GONE
        binding.homeApp7.visibility = View.GONE
        binding.homeApp8.visibility = View.GONE
    }

    private fun launchAppOrShortcut(
        appName: String,
        packageName: String,
        activityClassName: String?,
        shortcutId: String?,
        isShortcut: Boolean,
        userString: String,
        fallback: (() -> Unit)? = null,
    ) {
        if (appName.isEmpty()) {
            showLongPressToast()
            return
        }
        if (isShortcut && !shortcutId.isNullOrEmpty()) {
            launchShortcut(
                packageName = packageName,
                shortcutId = shortcutId,
                shortcutLabel = appName,
                userString = userString
            )
        } else if (packageName.isNotEmpty()) {
            launchApp(
                appName = appName,
                packageName = packageName,
                activityClassName = activityClassName,
                userString = userString
            )
        } else {
            fallback?.invoke()
        }
    }

    private fun launchShortcut(shortcutId: String, packageName: String, shortcutLabel: String, userString: String) {
        viewModel.selectedApp(
            AppModel.PinnedShortcut(
                shortcutId = shortcutId,
                appLabel = shortcutLabel,
                user = getUserHandleFromString(requireContext(), userString),
                key = null,
                appPackage = packageName,
                isNew = false,
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun launchApp(appName: String, packageName: String, activityClassName: String?, userString: String) {
        viewModel.selectedApp(
            AppModel.App(
                appLabel = appName,
                key = null,
                appPackage = packageName,
                activityClassName = activityClassName,
                isNew = false,
                user = getUserHandleFromString(requireContext(), userString)
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun homeAppClicked(location: Int) {
        val folder = prefs.getFolder(location)
        if (folder != null) {
            openFolder(folder)
            return
        }
        launchAppOrShortcut(
            appName = prefs.getAppName(location),
            packageName = prefs.getAppPackage(location),
            activityClassName = prefs.getAppActivityClassName(location),
            shortcutId = prefs.getShortcutId(location),
            isShortcut = prefs.getIsShortcut(location),
            userString = prefs.getAppUser(location)
        )
    }

    private fun openSwipeRightApp() {
        if (!prefs.swipeRightEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { openDialerApp(requireContext()) }
        )
    }

    private fun openSwipeLeftApp() {
        if (!prefs.swipeLeftEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { openCameraApp(requireContext()) }
        )
    }

    private fun showAppList(flag: Int, rename: Boolean = false, includeHiddenApps: Boolean = false) {
        viewModel.getAppList(includeHiddenApps)
        try {
            findNavController().navigate(
                R.id.action_mainFragment_to_appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
        } catch (e: Exception) {
            findNavController().navigate(
                R.id.appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
            e.printStackTrace()
        }
    }

    private fun lockPhone() {
        requireActivity().runOnUiThread {
            try {
                deviceManager.lockNow()
            } catch (e: SecurityException) {
                requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock), Toast.LENGTH_LONG)
                findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
            } catch (e: Exception) {
                requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                prefs.lockModeOn = false
            }
        }
    }

    private fun showStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.show(WindowInsets.Type.statusBars())
        else
            @Suppress("DEPRECATION", "InlinedApi")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
    }

    private fun hideStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.hide(WindowInsets.Type.statusBars())
        else {
            @Suppress("DEPRECATION")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_FULLSCREEN
            }
        }
    }

    private fun changeAppTheme() {
        if (prefs.dailyWallpaper.not()) return
        val changedAppTheme = getChangedAppTheme(requireContext(), prefs.appTheme)
        prefs.appTheme = changedAppTheme
        if (prefs.dailyWallpaper) {
            setPlainWallpaperByTheme(requireContext(), changedAppTheme)
            viewModel.setWallpaperWorker()
        }
        requireActivity().recreate()
    }

    private fun openScreenTimeDigitalWellbeing() {
        if (prefs.screenTimeAppPackage.isNotBlank()) {
            launchApp(
                "Screen Time",
                prefs.screenTimeAppPackage,
                prefs.screenTimeAppClassName,
                prefs.screenTimeAppUser
            )
            return
        }
        val intent = Intent()
        try {
            intent.setClassName(
                Constants.DIGITAL_WELLBEING_PACKAGE_NAME,
                Constants.DIGITAL_WELLBEING_ACTIVITY
            )
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                intent.setClassName(
                    Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME,
                    Constants.DIGITAL_WELLBEING_SAMSUNG_ACTIVITY
                )
                startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showLongPressToast() = requireContext().showToast(getString(R.string.long_press_to_select_app))

    private fun textOnClick(view: View) = onClick(view)

    private fun textOnLongClick(view: View) = onLongClick(view)

    private fun getSwipeGestureListener(context: Context): View.OnTouchListener {
        return object : OnSwipeTouchListener(context) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                openSwipeRightApp()
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                expandNotificationDrawer(requireContext())
            }

            override fun onLongClick() {
                super.onLongClick()
                try {
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                    viewModel.firstOpen(false)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onDoubleClick() {
                super.onDoubleClick()
                if (!prefs.lockModeOn) return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    binding.lock.performClick()
                else
                    lockPhone()
            }

            override fun onClick() {
                super.onClick()
                viewModel.checkForMessages.call()
            }
        }
    }

    private fun getViewSwipeTouchListener(context: Context, view: View): View.OnTouchListener {
        return object : ViewSwipeTouchListener(context, view) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                openSwipeRightApp()
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                expandNotificationDrawer(requireContext())
            }

            override fun onLongClick(view: View) {
                super.onLongClick(view)
                textOnLongClick(view)
            }

            override fun onClick(view: View) {
                super.onClick(view)
                textOnClick(view)
            }
        }
    }

    override fun onDestroyView() {
        quoteHandler.removeCallbacks(quoteTicker)
        binding.lateTagline.animate().cancel()
        binding.axxClock.animate().cancel()
        codedHomeController?.destroy()
        codedHomeController = null
        super.onDestroyView()
        _binding = null
    }
}