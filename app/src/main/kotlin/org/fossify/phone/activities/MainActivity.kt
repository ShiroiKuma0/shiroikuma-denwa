package org.fossify.phone.activities

import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.extensions.asPill
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.ActionMenuView
import androidx.viewpager.widget.ViewPager
import com.google.android.material.snackbar.Snackbar
import me.grantland.widget.AutofitHelper
import org.fossify.commons.dialogs.ChangeViewTypeDialog
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.PermissionRequiredDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.FAQItem
import org.fossify.commons.models.RadioItem
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.BuildConfig
import org.fossify.phone.R
import org.fossify.phone.adapters.ViewPagerAdapter
import org.fossify.phone.databinding.ActivityMainBinding
import org.fossify.phone.dialogs.ChangeSortingDialog
import org.fossify.phone.dialogs.FilesAccessRequest
import org.fossify.phone.dialogs.FilterContactSourcesDialog
import org.fossify.phone.dialogs.PendingRestoreDialog
import org.fossify.phone.extensions.clearMissedCalls
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.applyThemeFont
import org.fossify.phone.extensions.colorItemTitles
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.dropRenrakusakiCopies
import org.fossify.phone.extensions.getInstalledContactsAppPackage
import org.fossify.phone.extensions.handleFullScreenNotificationsPermission
import org.fossify.phone.extensions.holdsDialerRole
import org.fossify.phone.extensions.isRindenwaInstalled
import org.fossify.phone.extensions.launchContactsApp
import org.fossify.phone.extensions.launchRindenwa
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.extensions.launchCreateNewContactIntent
import org.fossify.phone.fragments.ContactsFragment
import org.fossify.phone.fragments.FavoritesFragment
import org.fossify.phone.fragments.MyViewPagerFragment
import org.fossify.phone.fragments.RecentsFragment
import org.fossify.phone.helpers.CONTACTS_APP_OPEN_TAB_EXTRA
import org.fossify.phone.helpers.DialpadPanel
import org.fossify.phone.helpers.OPEN_DIAL_PAD_AT_LAUNCH
import org.fossify.phone.helpers.PendingRestore
import org.fossify.phone.helpers.RECENTS_FILTER_NAME_EXTRA
import org.fossify.phone.helpers.RECENTS_FILTER_NUMBERS_EXTRA
import org.fossify.phone.helpers.RecentsHelper
import org.fossify.phone.helpers.SettingsExport
import org.fossify.phone.helpers.tabsList
import org.fossify.phone.models.Events
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

// The bar's fourth tab, 臨電話. Not a commons TAB_* mask and never stored in config.showTabs: it has no
// page here and is drawn whenever Rindenwa is installed.
private const val TAB_RINDENWA = -1

private const val DIALPAD_BUTTON_CORNER_DP = 16f
private const val DIALPAD_BUTTON_STROKE_DP = 3f
private const val DIALPAD_BUTTON_RIPPLE_ALPHA = 0.3f

class MainActivity : SimpleActivity() {
    override var isSearchBarEnabled = true
    
    private val binding by viewBinding(ActivityMainBinding::inflate)

    private var launchedDialer = false

    private val dialpadPanel by lazy {
        DialpadPanel(
            activity = this,
            binding = binding.dialpadPanel,
            dialpadButton = binding.mainDialpadButton,
            onQueryChanged = { getRecentsFragment()?.applyDialpadQuery(it) },
            onNotDefaultDialer = { launchSetDefaultDialerIntent() }
        )
    }
    private val filesAccess by lazy { FilesAccessRequest(this) }
    private var pendingRestoreDialog: PendingRestoreDialog? = null
    // A tab renrakusaki's bottom bar asked us to open, as a page position; consumed by the first tab
    // selection that runs after the launch, so a cold start lands on it instead of the default tab.
    private var requestedTab: Int? = null
    private var storedShowTabs = 0
    private var storedShowRindenwaTab = false
    private var storedFontSize = 0
    private var storedStartNameWithSurname = false
    var cachedContacts = ArrayList<Contact>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        appLaunched(BuildConfig.APPLICATION_ID)
        requestedTab = takeRequestedTab()
        takeRecentsFilter()
        if (savedInstanceState == null) takeStartByHand()
        setupOptionsMenu()
        refreshMenuItems()
        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.mainTabsHolder))

        EventBus.getDefault().register(this)
        launchedDialer = savedInstanceState?.getBoolean(OPEN_DIAL_PAD_AT_LAUNCH) ?: false

        if (isDefaultDialer()) {
            checkContactPermissions()

            if (!config.wasOverlaySnackbarConfirmed && !Settings.canDrawOverlays(this)) {
                val snackbar = Snackbar.make(
                    binding.mainHolder,
                    R.string.allow_displaying_over_other_apps,
                    Snackbar.LENGTH_INDEFINITE
                ).setAction(R.string.ok) {
                    config.wasOverlaySnackbarConfirmed = true
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }

                snackbar.setBackgroundTint(themeColor(ThemeSlot.SNACKBAR_GROUND))
                snackbar.setTextColor(themeColor(ThemeSlot.SNACKBAR_TEXT))
                // its action is a pill like every other, not a bare word
                snackbar.view.findViewById<TextView>(com.google.android.material.R.id.snackbar_action)?.asPill(main = true)
                snackbar.show()
            }

            handleFullScreenNotificationsPermission { granted ->
                if (!granted) {
                    toast(org.fossify.commons.R.string.notifications_disabled)
                }
            }
        } else {
            launchSetDefaultDialerIntent()
        }

        if (isQPlus() && (config.blockUnknownNumbers || config.blockHiddenNumbers)) {
            setDefaultCallerIdApp()
        }

        setupTabs()
        Contact.sorting = config.sorting
    }

    override fun onResume() {
        super.onResume()
        if (storedShowTabs != config.showTabs) {
            config.lastUsedViewPagerPage = 0
            System.exit(0)
            return
        }

        // 臨電話 installed or removed while we were away: its tab comes or goes with it
        if (storedShowRindenwaTab != showsRindenwaTab()) {
            recreate()
            return
        }

        updateMenuColors()
        updateTextColors(binding.mainHolder)
        styleDialpadButton()
        setupTabColors()

        getAllFragments().forEach {
            it?.setupColors(themeColor(ThemeSlot.TEXT), themeColor(ThemeSlot.PRIMARY), themeColor(ThemeSlot.PRIMARY))
        }

        val configStartNameWithSurname = config.startNameWithSurname
        if (storedStartNameWithSurname != configStartNameWithSurname) {
            getContactsFragment()?.startNameWithSurnameChanged(configStartNameWithSurname)
            getFavoritesFragment()?.startNameWithSurnameChanged(configStartNameWithSurname)
            storedStartNameWithSurname = config.startNameWithSurname
        }

        if (!binding.mainMenu.isSearchOpen) {
            refreshItems(true)
        }

        val configFontSize = config.fontSize
        if (storedFontSize != configFontSize) {
            getAllFragments().forEach {
                it?.fontSizeChanged()
            }
        }

        // if the Contacts-app hand-off got enabled while we sat on a hand-off page, move off it
        if (binding.viewPager.adapter != null && shouldOpenContactsAppForTab(binding.viewPager.currentItem)) {
            binding.viewPager.currentItem = handOffTabCount()
        }

        checkShortcuts()
        checkPendingRestore()
        Handler().postDelayed({
            getRecentsFragment()?.refreshItems()
        }, 2000)
    }

    override fun onPause() {
        super.onPause()
        storedShowTabs = config.showTabs
        storedStartNameWithSurname = config.startNameWithSurname
        config.lastUsedViewPagerPage = binding.viewPager.currentItem
    }

    // How we are handed back: renrakusaki's Recents tab relaunches this activity with CLEAR_TOP or
    // SINGLE_TOP, so the running instance is brought forward with the wanted tab rather than recreated.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeStartByHand()
        takeRequestedTab()?.let { binding.mainTabsHolder.getTabAt(it)?.select() }
        takeRecentsFilter()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        super.onActivityResult(requestCode, resultCode, resultData)
        // we don't really care about the result, the app can work without being the default Dialer too
        if (requestCode == REQUEST_CODE_SET_DEFAULT_DIALER) {
            checkContactPermissions()
            // The role is the one thing a held restore was waiting for — do not make 白い熊 wait for
            // the next launch to find out it went in.
            checkPendingRestore()
        } else if (requestCode == REQUEST_CODE_SET_DEFAULT_CALLER_ID && resultCode != Activity.RESULT_OK) {
            toast(R.string.must_make_default_caller_id_app, length = Toast.LENGTH_LONG)
            baseConfig.blockUnknownNumbers = false
            baseConfig.blockHiddenNumbers = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(OPEN_DIAL_PAD_AT_LAUNCH, launchedDialer)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshItems()
    }

    override fun onBackPressedCompat(): Boolean {
        if (dialpadPanel.hide()) {
            return true
        }

        if (binding.mainMenu.isSearchOpen) {
            binding.mainMenu.closeSearch()
            return true
        }

        val recentsFragment = getRecentsFragment()
        if (recentsFragment != null && getCurrentFragment() == recentsFragment && recentsFragment.clearFilterIfActive()) {
            return true
        }

        return false
    }

    override fun onDestroy() {
        super.onDestroy()
        EventBus.getDefault().unregister(this)
        filesAccess.onDestroyed()
    }

    private fun refreshMenuItems() {
        val currentFragment = getCurrentFragment()
        binding.mainMenu.requireToolbar().menu.apply {
            findItem(R.id.clear_call_history).isVisible = currentFragment == getRecentsFragment()
            findItem(R.id.sort).isVisible = currentFragment != getRecentsFragment()
            findItem(R.id.filter).isVisible = currentFragment != getRecentsFragment()
            findItem(R.id.create_new_contact).isVisible = currentFragment == getContactsFragment()
            findItem(R.id.change_view_type).isVisible = currentFragment == getFavoritesFragment()
            findItem(R.id.column_count).isVisible = currentFragment == getFavoritesFragment() && config.viewType == VIEW_TYPE_GRID
            findItem(R.id.more_apps_from_us).isVisible = resources.getBoolean(R.bool.is_google_play_build)
        }
    }

    private fun setupOptionsMenu() {
        binding.mainMenu.apply {
            requireToolbar().inflateMenu(R.menu.menu)
            toggleHideOnScroll(false)
            setupMenu()

            onSearchOpenListener = {
                post { styleSearchBar() }
            }

            onSearchClosedListener = {
                getAllFragments().forEach {
                    it?.onSearchQueryChanged("")
                }
                post { styleSearchBar() }
            }

            onSearchTextChangedListener = { text ->
                getCurrentFragment()?.onSearchQueryChanged(text)
            }

            requireToolbar().setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    R.id.clear_call_history -> clearCallHistory()
                    R.id.create_new_contact -> launchCreateNewContactIntent()
                    R.id.sort -> showSortingDialog(showCustomSorting = getCurrentFragment() is FavoritesFragment)
                    R.id.filter -> showFilterDialog()
                    R.id.more_apps_from_us -> launchMoreAppsFromUsIntent()
                    R.id.settings -> launchSettings()
                    R.id.change_view_type -> changeViewType()
                    R.id.column_count -> changeColumnCount()
                    R.id.about -> launchAbout()
                    else -> return@setOnMenuItemClickListener false
                }
                return@setOnMenuItemClickListener true
            }
        }
    }

    private fun changeColumnCount() {
        val items = ArrayList<RadioItem>()
        for (i in 1..CONTACTS_GRID_MAX_COLUMNS_COUNT) {
            items.add(RadioItem(i, resources.getQuantityString(R.plurals.column_counts, i, i)))
        }

        val currentColumnCount = config.contactsGridColumnCount
        RadioGroupDialog(this, ArrayList(items), currentColumnCount) {
            val newColumnCount = it as Int
            if (currentColumnCount != newColumnCount) {
                config.contactsGridColumnCount = newColumnCount
                getFavoritesFragment()?.columnCountChanged()
            }
        }
    }

    private fun changeViewType() {
        ChangeViewTypeDialog(this) {
            refreshMenuItems()
            getFavoritesFragment()?.refreshItems()
        }
    }

    private fun updateMenuColors() {
        binding.mainMenu.updateColors()
        styleSearchBar()
        styleTopBarMenu()
        setupOverflowLongPress()
    }

    // Long-press on the overflow ("hamburger") button opens the 白い熊 UI settings page. The button is
    // created lazily by the ActionMenuPresenter during layout, so attach via post; re-running each
    // resume is harmless (the listener is simply replaced).
    private fun setupOverflowLongPress() {
        val toolbar = binding.mainMenu.requireToolbar()
        toolbar.post {
            val actionMenuView = (0 until toolbar.childCount)
                .map { toolbar.getChildAt(it) }
                .filterIsInstance<ActionMenuView>()
                .firstOrNull() ?: return@post
            val overflowButton = (0 until actionMenuView.childCount)
                .map { actionMenuView.getChildAt(it) }
                .filterIsInstance<ImageView>()
                .firstOrNull() ?: return@post
            overflowButton.setOnLongClickListener {
                startActivity(Intent(this, ThemeActivity::class.java))
                true
            }
        }
    }

    // Tint the top bar's action + overflow ("hamburger") icons, and colour the overflow-menu item text.
    private fun styleTopBarMenu() {
        val iconColor = themeColor(ThemeSlot.MENU_ICON)
        val menuTextColor = themeColor(ThemeSlot.MENU_TEXT)
        val toolbar = binding.mainMenu.requireToolbar()
        toolbar.overflowIcon?.applyColorFilter(iconColor)
        val toolbarMenu = toolbar.menu
        for (i in 0 until toolbarMenu.size()) {
            toolbarMenu.getItem(i).icon?.applyColorFilter(iconColor)
        }
        toolbarMenu.colorItemTitles(menuTextColor)
    }

    // Apply the granular search-bar theme on top of the commons defaults (must run after updateColors).
    private fun styleSearchBar() {
        val menu = binding.mainMenu
        val radiusPx = 16f * resources.displayMetrics.density
        val strokePx = (2 * resources.displayMetrics.density).toInt()

        menu.findViewById<View>(org.fossify.commons.R.id.toolbar_container)?.background =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(themeColor(ThemeSlot.SEARCH_FILL))
                setStroke(strokePx, themeColor(ThemeSlot.SEARCH_BORDER))
            }

        menu.findViewById<EditText>(org.fossify.commons.R.id.top_toolbar_search)?.apply {
            setTextColor(themeColor(ThemeSlot.SEARCH_TEXT))
            setHintTextColor(themeColor(ThemeSlot.SEARCH_HINT))
            applyThemeFont(ThemeSlot.SEARCH_TEXT)
        }

        menu.findViewById<ImageView>(org.fossify.commons.R.id.top_toolbar_search_icon)
            ?.applyColorFilter(themeColor(ThemeSlot.SEARCH_ICON))
    }

    /**
     * Apply anything a restore had to hold, and keep asking until there is nothing left.
     *
     * Runs on every resume, which is what makes the guarantee real: whatever order 白い熊 does things
     * in on a new phone — restore first, dialer role later, or the other way round — the held data
     * goes in the first time the app is looked at with the role in place. The directory check is one
     * `list()` and the common case is an empty directory, so this costs nothing on a normal launch.
     */
    private fun checkPendingRestore() {
        if (pendingRestoreDialog != null || !PendingRestore.hasAny(this)) {
            return
        }
        ensureBackgroundThread {
            val outcome = PendingRestore.applyPending(this)
            runOnUiThread { onPendingRestoreChecked(outcome) }
        }
    }

    private fun onPendingRestoreChecked(outcome: PendingRestore.Outcome) {
        if (isFinishing || isDestroyed) {
            return
        }
        if (outcome.appliedAnything) {
            val summary = outcome.applied.entries.joinToString("・") { (item, count) ->
                "${getString(item.shortLabelRes)}: $count"
            }
            toast(getString(R.string.pending_restore_done, summary), Toast.LENGTH_LONG)
        }
        if (outcome.stillHeld.isEmpty()) {
            return
        }

        val lines = outcome.stillHeld.map { (item, held) ->
            getString(R.string.pending_restore_item, getString(item.shortLabelRes), held.count, held.reason)
        }
        val (label, action) = pendingRestorePrimary(outcome.stillHeld.keys)
        pendingRestoreDialog = PendingRestoreDialog(
            activity = this,
            lines = lines,
            primaryLabel = label,
            onPrimary = { pendingRestoreDialog = null; action() },
            onLater = { pendingRestoreDialog = null },
        ).apply { show() }
    }

    /**
     * The one button that would actually unblock the held data, in the order the blocks appear: the
     * dialer role gates the blocked numbers AND brings call-log access with it, so it is always the
     * first ask; the explicit call-log grant only matters when the role is somehow held without it.
     */
    private fun pendingRestorePrimary(held: Set<SettingsExport.Item>): Pair<String, () -> Unit> {
        if (!holdsDialerRole()) {
            return getString(R.string.pending_restore_set_dialer) to { launchSetDefaultDialerIntent() }
        }
        if (SettingsExport.Item.CALL_HISTORY in held && !hasPermission(PERMISSION_WRITE_CALL_LOG)) {
            return getString(R.string.pending_restore_grant) to {
                handlePermission(PERMISSION_WRITE_CALL_LOG) { checkPendingRestore() }
            }
        }
        return getString(R.string.pending_restore_retry) to { checkPendingRestore() }
    }

    private fun checkContactPermissions() {
        handlePermission(PERMISSION_READ_CONTACTS) {
            initFragments()
        }
    }

    private fun clearCallHistory() {
        val confirmationText = "${getString(R.string.clear_history_confirmation)}\n\n${getString(R.string.cannot_be_undone)}"
        ConfirmationDialog(this, confirmationText, destructive = true) {
            RecentsHelper(this).removeAllRecentCalls(this) {
                runOnUiThread {
                    getRecentsFragment()?.refreshItems(invalidate = true)
                }
            }
        }
    }

    @SuppressLint("NewApi")
    private fun checkShortcuts() {
        val appIconColor = config.appIconColor
        if (isNougatMR1Plus() && config.lastHandledShortcutColor != appIconColor) {
            val launchDialpad = getLaunchDialpadShortcut(appIconColor)

            try {
                shortcutManager.dynamicShortcuts = listOf(launchDialpad)
                config.lastHandledShortcutColor = appIconColor
            } catch (ignored: Exception) {
            }
        }
    }

    @SuppressLint("NewApi")
    private fun getLaunchDialpadShortcut(appIconColor: Int): ShortcutInfo {
        val newEvent = getString(R.string.dialpad)
        // a disc in the app icon's colour with the dialpad glyph on it, built here: the launcher draws the bitmap
        val inset = resources.getDimensionPixelSize(R.dimen.medium_margin)
        val glyph = resources.getDrawable(R.drawable.ic_dialpad_vector, theme)
        val drawable = LayerDrawable(arrayOf(circleDrawable(appIconColor), glyph)).apply {
            setLayerInset(1, inset, inset, inset, inset)
        }
        val bmp = drawable.convertToBitmap()

        val intent = Intent(this, DialpadActivity::class.java)
        intent.action = Intent.ACTION_VIEW
        return ShortcutInfo.Builder(this, "launch_dialpad")
            .setShortLabel(newEvent)
            .setLongLabel(newEvent)
            .setIcon(Icon.createWithBitmap(bmp))
            .setIntent(intent)
            .build()
    }

    private fun setupTabColors() {
        val activeView = binding.mainTabsHolder.getTabAt(binding.viewPager.currentItem)?.customView
        updateBottomTabItemColors(activeView, true, getSelectedTabDrawableIds()[binding.viewPager.currentItem])
        colorTabItem(activeView, themeColor(ThemeSlot.TAB_SELECTED))

        getInactiveTabIndexes(binding.viewPager.currentItem).forEach { index ->
            val inactiveView = binding.mainTabsHolder.getTabAt(index)?.customView
            updateBottomTabItemColors(inactiveView, false, getDeselectedTabDrawableIds()[index])
            colorTabItem(inactiveView, themeColor(ThemeSlot.TAB_UNSELECTED))
        }

        // the folder tabs behind the bar carry its background; the selected tab's label goes bold
        binding.mainTabsHolder.setBackgroundColor(Color.TRANSPARENT)
        binding.mainTabsFolder.setColors(themeColor(ThemeSlot.TAB_SELECTED), themeColor(ThemeSlot.TAB_BACKGROUND))
        for (index in 0 until binding.mainTabsHolder.tabCount) {
            boldTabLabel(binding.mainTabsHolder.getTabAt(index)?.customView, index == binding.viewPager.currentItem)
        }
    }

    // The dialpad button is traced, not filled: a rounded square with its frame, glyph and ground from
    // the floating-button roles — a ground of its own, so the list never shows through it.
    private fun styleDialpadButton() {
        val accent = uiColor(UiRole.FAB_FRAME)
        val density = resources.displayMetrics.density
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = DIALPAD_BUTTON_CORNER_DP * density
            setColor(uiColor(UiRole.FAB_GROUND))
            setStroke((DIALPAD_BUTTON_STROKE_DP * density).toInt(), accent)
        }
        val mask = GradientDrawable().apply {
            cornerRadius = DIALPAD_BUTTON_CORNER_DP * density
            setColor(Color.WHITE)
        }

        binding.mainDialpadButton.apply {
            background = RippleDrawable(ColorStateList.valueOf(accent.adjustAlpha(DIALPAD_BUTTON_RIPPLE_ALPHA)), shape, mask)
            val glyph = uiColor(UiRole.FAB_ICON)
            setImageDrawable(resources.getColoredDrawableWithColor(R.drawable.ic_dialpad_vector, glyph))
        }
    }

    private fun boldTabLabel(view: View?, bold: Boolean) {
        view?.findViewById<TextView>(org.fossify.commons.R.id.tab_item_label)
            ?.setTypeface(null, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun colorTabItem(view: View?, color: Int) {
        view?.findViewById<ImageView>(org.fossify.commons.R.id.tab_item_icon)?.applyColorFilter(color)
        view?.findViewById<TextView>(org.fossify.commons.R.id.tab_item_label)?.setTextColor(color)
    }

    private fun getInactiveTabIndexes(activeIndex: Int) = (0 until binding.mainTabsHolder.tabCount).filter { it != activeIndex }

    // One icon per tab of the bar, in bar order — the 臨電話 tab included, which is never the selected one
    private fun getSelectedTabDrawableIds(): List<Int> = barTabs().map {
        when (it) {
            TAB_FAVORITES -> R.drawable.ic_star_vector
            TAB_CONTACTS -> R.drawable.ic_person_vector
            TAB_CALL_HISTORY -> R.drawable.ic_clock_filled_vector
            else -> R.drawable.ic_simple_phone_vector
        }
    }

    private fun getDeselectedTabDrawableIds(): List<Int> = barTabs().map {
        when (it) {
            TAB_FAVORITES -> R.drawable.ic_star_outline_vector
            TAB_CONTACTS -> R.drawable.ic_person_outline_vector
            TAB_CALL_HISTORY -> R.drawable.ic_clock_vector
            else -> R.drawable.ic_simple_phone_vector
        }
    }

    private fun initFragments() {
        binding.viewPager.offscreenPageLimit = 2
        binding.viewPager.addOnPageChangeListener(object : ViewPager.OnPageChangeListener {
            override fun onPageScrollStateChanged(state: Int) {}

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {}

            override fun onPageSelected(position: Int) {
                binding.mainTabsHolder.getTabAt(position)?.select()
                getAllFragments().forEach {
                    it?.finishActMode()
                }
                refreshMenuItems()
            }
        })

        // selecting the proper tab sometimes glitches, add an extra selector to make sure we have it right
        binding.mainTabsHolder.onGlobalLayout {
            Handler().postDelayed({
                var wantedTab = getDefaultTab()

                // open the Recents tab if we got here by clicking a missed call notification
                if (intent.action == Intent.ACTION_VIEW && recentsPosition() >= 0) {
                    wantedTab = recentsPosition()
                }

                // a tab asked for by renrakusaki's bar outranks both — that is 白い熊 tapping one of our
                // own tabs, only from the other app
                requestedTab?.let { wantedTab = it }
                requestedTab = null

                binding.mainTabsHolder.getTabAt(wantedTab)?.select()
                refreshMenuItems()
            }, 100L)
        }

        binding.mainDialpadButton.setOnClickListener {
            if (canShowDialpadPanel()) {
                dialpadPanel.show()
            } else {
                launchDialpad()
            }
        }

        binding.viewPager.onGlobalLayout {
            refreshMenuItems()
        }

        if (config.openDialPadAtLaunch && !launchedDialer) {
            launchDialpad()
            launchedDialer = true
        }
    }

    private fun setupTabs() {
        binding.viewPager.adapter = null
        binding.mainTabsHolder.removeAllTabs()
        storedShowRindenwaTab = showsRindenwaTab()
        barTabs().forEach { tab ->
            binding.mainTabsHolder.newTab().setCustomView(R.layout.bottom_tablayout_item).apply {
                customView?.findViewById<ImageView>(R.id.tab_item_icon)?.setImageDrawable(getTabIcon(tab))
                customView?.findViewById<TextView>(R.id.tab_item_label)?.text = getTabLabel(tab)
                AutofitHelper.create(customView?.findViewById(R.id.tab_item_label))
                binding.mainTabsHolder.addTab(this)
            }
        }

        binding.mainTabsHolder.onTabSelectionChanged(
            tabUnselectedAction = {
                updateBottomTabItemColors(it.customView, false, getDeselectedTabDrawableIds()[it.position])
                boldTabLabel(it.customView, false)
            },
            tabSelectedAction = {
                if (barTabs().getOrNull(it.position) == TAB_RINDENWA) {
                    launchRindenwa()
                    // a tab without a page: the selection goes back to the page we are staying on
                    Handler().post {
                        binding.mainTabsHolder.getTabAt(sanitizeWantedTab(binding.viewPager.currentItem))?.select()
                    }
                    return@onTabSelectionChanged
                }

                if (shouldOpenContactsAppForTab(it.position)) {
                    launchContactsApp(tabMaskAt(it.position))
                    // bounce the selection back to the page we are actually staying on
                    Handler().post {
                        binding.mainTabsHolder.getTabAt(sanitizeWantedTab(binding.viewPager.currentItem))?.select()
                    }
                    return@onTabSelectionChanged
                }

                dialpadPanel.hide()
                getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                binding.viewPager.currentItem = it.position
                updateBottomTabItemColors(it.customView, true, getSelectedTabDrawableIds()[it.position])
                boldTabLabel(it.customView, true)

                if (it.position == recentsPosition()) {
                    clearMissedCalls()
                }
            }
        )

        binding.mainTabsHolder.beGoneIf(binding.mainTabsHolder.tabCount == 1)
        binding.mainTabsFolder.beGoneIf(binding.mainTabsHolder.tabCount == 1)
        binding.mainTabsFolder.attach(binding.mainTabsHolder)
        storedShowTabs = config.showTabs
        storedStartNameWithSurname = config.startNameWithSurname
    }

    private fun getTabIcon(tab: Int): Drawable {
        val drawableId = when (tab) {
            TAB_FAVORITES -> R.drawable.ic_star_vector
            TAB_CONTACTS -> R.drawable.ic_person_vector
            TAB_CALL_HISTORY -> R.drawable.ic_clock_vector
            else -> R.drawable.ic_simple_phone_vector
        }

        return resources.getColoredDrawableWithColor(drawableId, themeColor(ThemeSlot.TAB_UNSELECTED))
    }

    // The last two are named for the apps, exactly so, in every language: 電話 is our own call history
    // and 臨電話 the SIP one next door
    private fun getTabLabel(tab: Int): String {
        val stringId = when (tab) {
            TAB_FAVORITES -> R.string.favorites_tab
            TAB_CONTACTS -> R.string.contacts_tab
            TAB_CALL_HISTORY -> R.string.tab_denwa
            else -> R.string.tab_rindenwa
        }

        return resources.getString(stringId)
    }

    private fun refreshItems(openLastTab: Boolean = false) {
        if (isDestroyed || isFinishing) {
            return
        }

        binding.apply {
            if (viewPager.adapter == null) {
                viewPager.adapter = ViewPagerAdapter(this@MainActivity)
                viewPager.currentItem = requestedTab
                    ?: if (openLastTab) sanitizeWantedTab(config.lastUsedViewPagerPage) else getDefaultTab()
                viewPager.onGlobalLayout {
                    refreshFragments()
                }
            } else {
                refreshFragments()
            }
        }
    }

    private fun launchDialpad() {
        Intent(applicationContext, DialpadActivity::class.java).apply {
            startActivity(this)
        }
    }

    // The keypad only makes sense over the call log, which is what it filters. Anywhere else — and
    // that is only reachable with the Contacts-app hand-off turned off — the separate screen opens.
    private fun canShowDialpadPanel(): Boolean {
        return getRecentsFragment() != null && binding.viewPager.currentItem == recentsPosition()
    }

    fun refreshFragments() {
        cacheContacts()
        getContactsFragment()?.refreshItems()
        getFavoritesFragment()?.refreshItems()
        getRecentsFragment()?.refreshItems()
    }

    private fun getAllFragments(): ArrayList<MyViewPagerFragment<*>?> {
        val fragments = arrayListOf<MyViewPagerFragment<*>?>()
        visibleTabs().forEach {
            fragments.add(
                when (it) {
                    TAB_FAVORITES -> getFavoritesFragment()
                    TAB_CONTACTS -> getContactsFragment()
                    else -> getRecentsFragment()
                }
            )
        }

        return fragments
    }

    private fun getCurrentFragment(): MyViewPagerFragment<*>? = getAllFragments().getOrNull(binding.viewPager.currentItem)

    private fun getContactsFragment(): ContactsFragment? = findViewById(R.id.contacts_fragment)

    private fun getFavoritesFragment(): FavoritesFragment? = findViewById(R.id.favorites_fragment)

    private fun getRecentsFragment(): RecentsFragment? = findViewById(R.id.recents_fragment)

    // Favorites and Contacts are always the first tabs, so the hand-off tabs occupy positions 0 until this count.
    private fun handOffTabCount(): Int {
        var count = 0
        if (config.showTabs and TAB_CONTACTS != 0) count++
        if (config.showTabs and TAB_FAVORITES != 0) count++
        return count
    }

    // When on, tapping (or swiping to) the Contacts or Favorites tab opens the Contacts app on the matching
    // tab instead of the built-in list. Requires a tab that stays in the dialer (i.e. Recents shown).
    private fun shouldOpenContactsAppForTab(position: Int): Boolean {
        return config.openContactsAppForTab
                && position < handOffTabCount()
                && visibleTabs().size > handOffTabCount()
                && getInstalledContactsAppPackage() != null
    }

    // The TAB_* masks of the pages actually shown, in bar order — the source of both page positions and
    // count. Read from the config rather than the tab bar, so it also answers before the bar has been built.
    private fun visibleTabs() = tabsList.filter { config.showTabs and it != 0 }

    // The bar itself: our pages, then 臨電話 — a tab with no page behind it, drawn only when Rindenwa is
    // installed and only beside our own call history, whose SIP twin it is.
    private fun barTabs() = if (showsRindenwaTab()) visibleTabs() + TAB_RINDENWA else visibleTabs()

    private fun showsRindenwaTab() = config.showTabs and TAB_CALL_HISTORY != 0 && isRindenwaInstalled()

    // The page (and tab) position of our call history, or -1 when it is switched off
    private fun recentsPosition() = visibleTabs().indexOf(TAB_CALL_HISTORY)

    // The TAB_* mask of the tab shown at the given position.
    private fun tabMaskAt(position: Int) = visibleTabs().getOrNull(position) ?: 0

    // A tab renrakusaki or rindenwa asked us to open, as a page position: the mirror of the extra we send,
    // arriving when the 電話 tab on their copy of the shared bar is tapped. Consumed on read, and honored
    // only for a
    // tab that stays in the dialer — a request for Contacts or Favorites would bounce us straight back out.
    // Only an opening from the launcher: not a sister app's tab, nor a request from another app
    private fun takeStartByHand() {
        if (intent.getBooleanExtra(STARTED_BY_HAND, false)) filesAccess.onStarted()
        intent.removeExtra(STARTED_BY_HAND)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        filesAccess.onFocusChanged(hasFocus)
    }

    private fun takeRequestedTab(): Int? {
        val wantedMask = intent.getIntExtra(CONTACTS_APP_OPEN_TAB_EXTRA, 0)
        if (wantedMask == 0) {
            return null
        }

        intent.removeExtra(CONTACTS_APP_OPEN_TAB_EXTRA)
        val position = visibleTabs().indexOf(wantedMask)
        return position.takeIf { it >= 0 && !shouldOpenContactsAppForTab(it) }
    }

    // A contact renrakusaki wants the whole call history of: its numbers narrow Recents, under a banner
    // naming it. Consumed on read like the tab request it travels with; the fragment is part of our own
    // layout, so it exists already and applies the filter as soon as the log has loaded.
    private fun takeRecentsFilter() {
        val numbers = intent.getStringArrayListExtra(RECENTS_FILTER_NUMBERS_EXTRA) ?: return
        val name = intent.getStringExtra(RECENTS_FILTER_NAME_EXTRA).orEmpty()
        intent.removeExtra(RECENTS_FILTER_NUMBERS_EXTRA)
        intent.removeExtra(RECENTS_FILTER_NAME_EXTRA)
        getRecentsFragment()?.applyNumbersFilter(numbers, name)
    }

    // Programmatic selections (default tab, last used page) must not land on a hand-off page,
    // otherwise the dialer would bounce into the Contacts app right at launch.
    private fun sanitizeWantedTab(position: Int) = if (shouldOpenContactsAppForTab(position)) handOffTabCount() else position

    private fun getDefaultTab(): Int {
        val wantedTab = when (config.defaultTab) {
            TAB_LAST_USED -> config.lastUsedViewPagerPage.takeIf { it < visibleTabs().size } ?: 0
            TAB_FAVORITES, TAB_CONTACTS -> visibleTabs().indexOf(config.defaultTab).coerceAtLeast(0)
            else -> recentsPosition().coerceAtLeast(0)
        }

        return sanitizeWantedTab(wantedTab)
    }

    private fun launchSettings() {
        hideKeyboard()
        startActivity(Intent(applicationContext, SettingsActivity::class.java))
    }

    private fun launchAbout() {
        val licenses = LICENSE_GLIDE or LICENSE_INDICATOR_FAST_SCROLL or LICENSE_AUTOFITTEXTVIEW

        val faqItems = arrayListOf(
            FAQItem(R.string.faq_1_title, R.string.faq_1_text),
            FAQItem(R.string.faq_2_title, R.string.faq_2_text),
            FAQItem(R.string.faq_3_title, R.string.faq_3_text),
            FAQItem(R.string.faq_9_title_commons, R.string.faq_9_text_commons)
        )

        if (resources.getBoolean(R.bool.is_google_play_build)) {
            faqItems.add(FAQItem(R.string.faq_2_title_commons, R.string.faq_2_text_commons))
            faqItems.add(FAQItem(R.string.faq_6_title_commons, R.string.faq_6_text_commons))
        }

        startAboutActivity(R.string.app_name, licenses, BuildConfig.VERSION_NAME, faqItems, true)
    }

    private fun showSortingDialog(showCustomSorting: Boolean) {
        ChangeSortingDialog(this, showCustomSorting) {
            getFavoritesFragment()?.refreshItems {
                if (binding.mainMenu.isSearchOpen) {
                    getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                }
            }

            getContactsFragment()?.refreshItems {
                if (binding.mainMenu.isSearchOpen) {
                    getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                }
            }
        }
    }

    private fun showFilterDialog() {
        FilterContactSourcesDialog(this) {
            getFavoritesFragment()?.refreshItems {
                if (binding.mainMenu.isSearchOpen) {
                    getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                }
            }

            getContactsFragment()?.refreshItems {
                if (binding.mainMenu.isSearchOpen) {
                    getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                }
            }

            getRecentsFragment()?.refreshItems {
                if (binding.mainMenu.isSearchOpen) {
                    getCurrentFragment()?.onSearchQueryChanged(binding.mainMenu.getCurrentQuery())
                }
            }
        }
    }

    fun cacheContacts() {
        val privateCursor = getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true)
        ContactsHelper(this).getContacts(getAll = true, showOnlyContactsWithNumbers = true) { contacts ->
            if (SMT_PRIVATE !in config.ignoredContactSources) {
                val privateContacts = MyContactsContentProvider.getContacts(this, privateCursor)
                if (privateContacts.isNotEmpty()) {
                    contacts.dropRenrakusakiCopies(this, privateContacts)
                    contacts.addAll(privateContacts)
                    contacts.sort()
                }
            }

            try {
                cachedContacts.clear()
                cachedContacts.addAll(contacts)
            } catch (ignored: Exception) {
            }
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refreshCallLog(event: Events.RefreshCallLog) {
        getRecentsFragment()?.refreshItems()
    }

    companion object {
        /** The launcher's icon was tapped ([SplashActivity]). */
        const val STARTED_BY_HAND = "shiroikuma_started_by_hand"
    }
}
