package org.fossify.phone.adapters

import org.fossify.commons.extensions.circleRippleDrawable
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.provider.CallLog.Calls
import android.telephony.PhoneNumberUtils
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.TextUtils
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.bumptech.glide.Glide
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.Phonenumber
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
import org.fossify.commons.adapters.MyRecyclerViewListAdapter
import org.fossify.commons.models.RadioItem
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.addBlockedNumber
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.copyToClipboard
import org.fossify.commons.extensions.formatDateOrTime
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.getPhoneNumberTypeText
import org.fossify.commons.extensions.getTextSize
import org.fossify.commons.extensions.highlightTextPart
import org.fossify.commons.extensions.launchSendSMSIntent
import org.fossify.commons.extensions.normalizePhoneNumber
import org.fossify.commons.extensions.setupSwipeToCall
import org.fossify.commons.extensions.setupViewBackground
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toImperialDateString
import org.fossify.commons.helpers.PERMISSION_WRITE_CALL_LOG
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.commons.helpers.SwipeToCallCallback
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.isNougatPlus
import org.fossify.commons.models.contacts.Contact
import org.fossify.commons.views.MyRecyclerView
import org.fossify.phone.R
import org.fossify.phone.activities.MainActivity
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ItemDialpadContactBinding
import org.fossify.phone.databinding.ItemRecentCallBinding
import org.fossify.phone.databinding.ItemRecentsDateBinding
import org.fossify.phone.dialogs.DeclineMessagesEditor
import org.fossify.phone.dialogs.ShowGroupedCallsDialog
import org.fossify.phone.dialogs.SimBadgeDialog
import org.fossify.phone.extensions.areMultipleSIMsAvailable
import org.fossify.phone.extensions.callContactWithSimWithConfirmationCheck
import org.fossify.phone.extensions.applyThemeFont
import org.fossify.phone.extensions.colorItemTitles
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.formatCallDuration
import org.fossify.phone.extensions.formatCallTime
import org.fossify.phone.extensions.formatPhoneNumber
import org.fossify.phone.extensions.getCallLogRegion
import org.fossify.phone.extensions.numberOrigin
import org.fossify.phone.extensions.showFlag
import org.fossify.phone.extensions.showSpamMark
import org.fossify.phone.extensions.setDefaultPhoneNumber
import org.fossify.phone.extensions.getDayCode
import org.fossify.phone.extensions.getSimSwipeColors
import org.fossify.phone.extensions.openMessages
import org.fossify.phone.extensions.simTextColor
import org.fossify.phone.extensions.simTextStyle
import org.fossify.phone.extensions.startAddContactIntent
import org.fossify.phone.extensions.startCallWithConfirmationCheck
import org.fossify.phone.extensions.startContactDetailsIntent
import org.fossify.phone.extensions.startEditContactIntent
import org.fossify.phone.extensions.styleContextualActionBar
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.ThemeDimen
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.extensions.themeDimenDp
import org.fossify.phone.helpers.MenuPills
import org.fossify.phone.helpers.RecentsHelper
import org.fossify.phone.interfaces.RefreshItemsListener
import org.fossify.phone.models.CallLogItem
import org.fossify.phone.models.RecentCall
import org.joda.time.DateTime
import java.util.Locale

class RecentCallsAdapter(
    activity: SimpleActivity,
    recyclerView: MyRecyclerView,
    private val refreshItemsListener: RefreshItemsListener?,
    private val showOverflowMenu: Boolean,
    private val itemDelete: (List<RecentCall>) -> Unit = {},
    private val enableSwipeToCall: Boolean = false,
    itemClick: (Any) -> Unit,
    val profileIconClick: ((Any) -> Unit)? = null
) : MyRecyclerViewListAdapter<CallLogItem>(activity, recyclerView, RecentCallsDiffCallback(), itemClick) {

    private lateinit var outgoingCallIcon: Drawable
    private lateinit var unansweredCallIcon: Drawable
    private lateinit var incomingCallIcon: Drawable
    private lateinit var incomingMissedCallIcon: Drawable
    var fontSize: Float = activity.getTextSize()
    private val areMultipleSIMsAvailable = activity.areMultipleSIMsAvailable()
    private var missedCallColor = activity.themeColor(ThemeSlot.CALL_LOG_MISSED)
    private var nameColor = activity.themeColor(ThemeSlot.CALL_LOG_NAME)
    private var subtitleColor = activity.themeColor(ThemeSlot.CALL_LOG_SUBTITLE)
    private var numberColor = activity.themeColor(ThemeSlot.CALL_LOG_NUMBER)
    private var numberLabelColor = activity.themeColor(ThemeSlot.CALL_LOG_NUMBER_LABEL)
    private var durationColor = activity.themeColor(ThemeSlot.CALL_LOG_DURATION)
    private var countryColor = activity.themeColor(ThemeSlot.CALL_LOG_COUNTRY)
    private var messageActionColor = activity.themeColor(ThemeSlot.CALL_LOG_ACTION_MESSAGE)
    private var callActionColor = activity.themeColor(ThemeSlot.CALL_LOG_ACTION_CALL)
    private var dateColor = activity.themeColor(ThemeSlot.CALL_LOG_DATE)
    private var dayDateColor = activity.themeColor(ThemeSlot.CALL_LOG_DAY_DATE)
    private var callDividerColor = activity.themeColor(ThemeSlot.CALL_LOG_DIVIDER)
    private var dayDividerColor = activity.themeColor(ThemeSlot.CALL_LOG_DAY_DIVIDER)
    private var dateUnderlineColor = activity.themeColor(ThemeSlot.CALL_LOG_DATE_UNDERLINE)
    private var callDividerThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DIVIDER_THICKNESS)
    private var dayDividerThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DAY_DIVIDER_THICKNESS)
    private var dateUnderlineThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DATE_UNDERLINE_THICKNESS)
    private var incomingIconColor = activity.themeColor(ThemeSlot.CALL_LOG_INCOMING)
    private var outgoingIconColor = activity.themeColor(ThemeSlot.CALL_LOG_OUTGOING)
    private var unansweredColor = activity.themeColor(ThemeSlot.CALL_LOG_UNANSWERED)
    private var textToHighlight = ""
    private var durationPadding = resources.getDimension(R.dimen.normal_margin).toInt()
    private var phoneNumberUtilInstance: PhoneNumberUtil = PhoneNumberUtil.getInstance()
    private var phoneNumberOfflineGeocoderInstance: PhoneNumberOfflineGeocoder = PhoneNumberOfflineGeocoder.getInstance()
    // Read once: the SIM's country does not change while a list is on screen, and it is what a
    // number stored without a country code has to be parsed against. See Context.getCallLogRegion.
    private val callLogRegion = activity.getCallLogRegion()
    private var simTextColor = activity.simTextColor()
    private var simTextStyle = activity.simTextStyle()

    // The line between two calls of one day: thin, inset from both screen edges, and absent under a
    // day's last call, where the day's own line follows. Drawn as a decoration rather than a view in
    // the row, so it is right again as soon as a neighbour is added or removed without a rebind.
    // Rindenwa draws the same line from the same two /style keys.
    private val callDividerPaint = Paint()
    private val callDividerDecoration = object : RecyclerView.ItemDecoration() {
        override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            if (callDividerThicknessDp <= 0) return
            val thickness = callDividerThicknessDp * parent.resources.displayMetrics.density
            val inset = parent.resources.getDimension(org.fossify.commons.R.dimen.activity_margin)
            val items = currentList
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                val position = parent.getChildAdapterPosition(child)
                if (items.getOrNull(position) !is RecentCall || items.getOrNull(position + 1) !is RecentCall) continue
                callDividerPaint.color = callDividerColor
                callDividerPaint.alpha = (callDividerPaint.alpha * child.alpha).toInt()
                val bottom = child.bottom + child.translationY
                c.drawRect(
                    parent.paddingLeft + inset, bottom - thickness,
                    parent.width - parent.paddingRight - inset, bottom, callDividerPaint
                )
            }
        }
    }

    init {
        initDrawables()
        recyclerView.addItemDecoration(callDividerDecoration)
        setupDragListener(true)
        setHasStableIds(true)
        (recyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false

        if (enableSwipeToCall && activity.config.swipeToCall && areMultipleSIMsAvailable) {
            val (sim1Color, sim2Color) = activity.getSimSwipeColors()
            recyclerView.setupSwipeToCall(
                SwipeToCallCallback(
                    activity = activity,
                    sim1Color = sim1Color,
                    sim2Color = sim2Color,
                    canSwipe = { position ->
                        val call = currentList.getOrNull(position) as? RecentCall
                        selectedKeys.isEmpty() && call != null && !call.isUnknownNumber
                    },
                    onSwipe = { position, useSim1 -> swipeCall(position, useSim1) },
                    simTextColor = activity.simTextColor(),
                    dialingText = activity.getString(R.string.dialing),
                )
            )
        }
    }

    private fun swipeCall(position: Int, useSim1: Boolean) {
        val call = currentList.getOrNull(position) as? RecentCall ?: return
        activity.callContactWithSimWithConfirmationCheck(call.phoneNumber, call.name, useSim1)
    }

    override fun getActionMenuId() = R.menu.cab_recent_calls

    override fun prepareActionMode(menu: Menu) {
        val hasMultipleSIMs = activity.areMultipleSIMsAvailable()
        val selectedItems = getSelectedItems()
        val isOneItemSelected = selectedItems.size == 1
        val selectedNumber = "tel:${getSelectedPhoneNumber()}"
        // the contact behind the selection, if the call log found one — what "view" and "edit" act on
        val selectedContact = if (isOneItemSelected) findContactByCall(selectedItems.first()) else null

        menu.apply {
            findItem(R.id.cab_call_sim_1).isVisible = hasMultipleSIMs && isOneItemSelected
            findItem(R.id.cab_call_sim_2).isVisible = hasMultipleSIMs && isOneItemSelected
            findItem(R.id.cab_remove_default_sim).isVisible = isOneItemSelected && (activity.config.getCustomSIM(selectedNumber) ?: "") != ""

            findItem(R.id.cab_block_number).title = activity.getString(R.string.block_number)
            findItem(R.id.cab_block_number).isVisible = isNougatPlus()
            findItem(R.id.cab_add_number).isVisible = isOneItemSelected
            findItem(R.id.cab_copy_number).isVisible = isOneItemSelected
            findItem(R.id.cab_show_call_details).isVisible = isOneItemSelected
            findItem(R.id.cab_view_details).isVisible = selectedContact != null
            findItem(R.id.cab_edit_contact).isVisible = selectedContact != null
            findItem(R.id.cab_decline_messages).isVisible = isOneItemSelected && !selectedItems.first().isUnknownNumber
        }

        activity.styleContextualActionBar(actMode, menu)
    }

    @Suppress("CyclomaticComplexMethod") // a flat dispatch: one branch per menu item, by design
    override fun actionItemPressed(id: Int) {
        if (selectedKeys.isEmpty()) {
            return
        }

        when (id) {
            R.id.cab_call_sim_1 -> callContact(true)
            R.id.cab_call_sim_2 -> callContact(false)
            R.id.cab_remove_default_sim -> removeDefaultSIM()
            R.id.cab_block_number -> askConfirmBlock()
            R.id.cab_add_number -> addNumberToContact()
            R.id.cab_send_sms -> sendSMS()
            R.id.cab_show_call_details -> showCallDetails()
            R.id.cab_copy_number -> copyNumber()
            R.id.cab_remove -> askConfirmRemove()
            R.id.cab_select_all -> selectAll()
            R.id.cab_view_details -> launchContactDetailsIntent(findContactByCall(getSelectedItems().first()))
            R.id.cab_edit_contact -> launchEditContactIntent(findContactByCall(getSelectedItems().first()))
            R.id.cab_decline_messages -> editDeclineMessages(getSelectedItems().first())
        }
    }

    override fun getItemId(position: Int) = currentList[position].getItemId().toLong()

    override fun getSelectableItemCount() = currentList.filterIsInstance<RecentCall>().size

    override fun getIsItemSelectable(position: Int) = currentList.getOrNull(position) is RecentCall

    override fun getItemSelectionKey(position: Int) = currentList.getOrNull(position)?.getItemId()

    override fun getItemKeyPosition(key: Int) = currentList.indexOfFirst { it.getItemId() == key }

    override fun onActionModeCreated() {}

    override fun onActionModeDestroyed() {}

    override fun getItemViewType(position: Int): Int {
        return when (currentList[position]) {
            is CallLogItem.Date -> VIEW_TYPE_DATE
            is CallLogItem.ContactsHeader -> VIEW_TYPE_CONTACTS_HEADER
            is CallLogItem.ContactSuggestion -> VIEW_TYPE_CONTACT
            is RecentCall -> VIEW_TYPE_CALL
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val viewHolder = when (viewType) {
            VIEW_TYPE_DATE -> RecentCallDateViewHolder(
                ItemRecentsDateBinding.inflate(layoutInflater, parent, false)
            )

            VIEW_TYPE_CALL -> RecentCallViewHolder(
                ItemRecentCallBinding.inflate(layoutInflater, parent, false)
            )

            VIEW_TYPE_CONTACTS_HEADER -> ContactsHeaderViewHolder(
                ItemRecentsDateBinding.inflate(layoutInflater, parent, false)
            )

            VIEW_TYPE_CONTACT -> ContactSuggestionViewHolder(
                ItemDialpadContactBinding.inflate(layoutInflater, parent, false)
            )

            else -> throw IllegalArgumentException("Unknown view type: $viewType")
        }

        return viewHolder
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        // A holder can come back from an interrupted swipe-to-call still translated off-screen
        // (the call screen cuts off ItemTouchHelper's cleanup) — never render a row displaced.
        holder.itemView.translationX = 0f
        val callRecord = currentList[position]
        when (holder) {
            is RecentCallDateViewHolder -> holder.bind(callRecord as CallLogItem.Date)
            is RecentCallViewHolder -> holder.bind(callRecord as RecentCall)
            is ContactsHeaderViewHolder -> holder.bind()
            is ContactSuggestionViewHolder -> holder.bind(callRecord as CallLogItem.ContactSuggestion)
        }

        bindViewHolder(holder)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        if (!activity.isDestroyed && !activity.isFinishing) {
            if (holder is RecentCallViewHolder) {
                Glide.with(activity).clear(holder.binding.itemRecentsImage)
            } else if (holder is ContactSuggestionViewHolder) {
                Glide.with(activity).clear(holder.binding.itemDialpadContactImage)
            }
        }
    }

    override fun submitList(list: List<CallLogItem>?) {
        val layoutManager = recyclerView.layoutManager!!
        val recyclerViewState = layoutManager.onSaveInstanceState()
        super.submitList(list) {
            layoutManager.onRestoreInstanceState(recyclerViewState)
        }
    }

    fun initDrawables() {
        // Re-read every themed colour/thickness so a change in the UI page shows on the next bind
        // (setupColors → initDrawables runs when we return from settings, before the list re-binds).
        missedCallColor = activity.themeColor(ThemeSlot.CALL_LOG_MISSED)
        nameColor = activity.themeColor(ThemeSlot.CALL_LOG_NAME)
        subtitleColor = activity.themeColor(ThemeSlot.CALL_LOG_SUBTITLE)
        numberColor = activity.themeColor(ThemeSlot.CALL_LOG_NUMBER)
        numberLabelColor = activity.themeColor(ThemeSlot.CALL_LOG_NUMBER_LABEL)
        durationColor = activity.themeColor(ThemeSlot.CALL_LOG_DURATION)
        countryColor = activity.themeColor(ThemeSlot.CALL_LOG_COUNTRY)
        messageActionColor = activity.themeColor(ThemeSlot.CALL_LOG_ACTION_MESSAGE)
        callActionColor = activity.themeColor(ThemeSlot.CALL_LOG_ACTION_CALL)
        dateColor = activity.themeColor(ThemeSlot.CALL_LOG_DATE)
        dayDateColor = activity.themeColor(ThemeSlot.CALL_LOG_DAY_DATE)
        callDividerColor = activity.themeColor(ThemeSlot.CALL_LOG_DIVIDER)
        dayDividerColor = activity.themeColor(ThemeSlot.CALL_LOG_DAY_DIVIDER)
        dateUnderlineColor = activity.themeColor(ThemeSlot.CALL_LOG_DATE_UNDERLINE)
        callDividerThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DIVIDER_THICKNESS)
        dayDividerThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DAY_DIVIDER_THICKNESS)
        dateUnderlineThicknessDp = activity.themeDimenDp(ThemeDimen.CALL_LOG_DATE_UNDERLINE_THICKNESS)
        incomingIconColor = activity.themeColor(ThemeSlot.CALL_LOG_INCOMING)
        outgoingIconColor = activity.themeColor(ThemeSlot.CALL_LOG_OUTGOING)
        unansweredColor = activity.themeColor(ThemeSlot.CALL_LOG_UNANSWERED)
        simTextColor = activity.simTextColor()
        simTextStyle = activity.simTextStyle()

        outgoingCallIcon = resources.getColoredDrawableWithColor(R.drawable.ic_call_made_vector, outgoingIconColor)
        unansweredCallIcon = resources.getColoredDrawableWithColor(R.drawable.ic_call_made_vector, unansweredColor)
        incomingCallIcon = resources.getColoredDrawableWithColor(R.drawable.ic_call_received_vector, incomingIconColor)
        incomingMissedCallIcon = resources.getColoredDrawableWithColor(R.drawable.ic_call_missed_vector, missedCallColor)
    }

    private fun callContact(useSimOne: Boolean) {
        val phoneNumber = getSelectedPhoneNumber() ?: return
        val name = getSelectedName() ?: return

        activity.callContactWithSimWithConfirmationCheck(phoneNumber, name, useSimOne)
    }

    private fun callContact() {
        val phoneNumber = getSelectedPhoneNumber() ?: return
        val name = getSelectedName() ?: return

        (activity as SimpleActivity).startCallWithConfirmationCheck(phoneNumber, name)
    }

    private fun removeDefaultSIM() {
        val phoneNumber = getSelectedPhoneNumber() ?: return
        activity.config.removeCustomSIM(phoneNumber)
        finishActMode()
    }

    private fun askConfirmBlock() {
        val numbers = TextUtils.join(", ", getSelectedItems().distinctBy { it.phoneNumber }.map { it.phoneNumber })
        val baseString = R.string.block_confirmation
        val question = String.format(resources.getString(baseString), numbers)

        ConfirmationDialog(activity, question) {
            blockNumbers()
        }
    }

    private fun blockNumbers() {
        if (selectedKeys.isEmpty()) {
            return
        }

        val callsToBlock = getSelectedItems()
        ensureBackgroundThread {
            callsToBlock.map { it.phoneNumber }.forEach { number ->
                activity.addBlockedNumber(number)
            }

            val recentCalls = currentList.toMutableList().also { it.removeAll(callsToBlock) }
            activity.runOnUiThread {
                submitList(recentCalls)
                finishActMode()
            }
        }
    }

    private fun addNumberToContact() {
        val phoneNumber = getSelectedPhoneNumber() ?: return
        activity.startAddContactIntent(phoneNumber)
    }

    private fun sendSMS() {
        val numbers = getSelectedItems().map { it.phoneNumber }
        val recipient = TextUtils.join(";", numbers)
        activity.launchSendSMSIntent(recipient)
    }

    private fun showCallDetails() {
        val recentCall = getSelectedItems().firstOrNull() ?: return
        val recentCalls = recentCall.groupedCalls ?: listOf(recentCall)
        ShowGroupedCallsDialog(activity, recentCalls)
    }

    private fun copyNumber() {
        val recentCall = getSelectedItems().firstOrNull() ?: return
        activity.copyToClipboard(recentCall.phoneNumber)
        finishActMode()
    }

    private fun askConfirmRemove() {
        ConfirmationDialog(activity, activity.getString(R.string.remove_confirmation), destructive = true) {
            activity.handlePermission(PERMISSION_WRITE_CALL_LOG) {
                removeRecents()
            }
        }
    }

    private fun removeRecents() {
        if (selectedKeys.isEmpty()) {
            return
        }

        val callsToRemove = getSelectedItems()
        val idsToRemove = ArrayList<Int>()
        callsToRemove.forEach {
            idsToRemove.add(it.id)
            it.groupedCalls?.mapTo(idsToRemove) { call -> call.id }
        }

        RecentsHelper(activity).removeRecentCalls(idsToRemove) {
            itemDelete(callsToRemove)
            val recentCalls = currentList.toMutableList().also { it.removeAll(callsToRemove) }
            activity.runOnUiThread {
                refreshItemsListener?.refreshItems()
                submitList(recentCalls)
                finishActMode()
            }
        }
    }

    /**
     * Stars or unstars the contact behind a call log row. Favorites live in the contacts provider as
     * `starred`, which is what the Favorites tab reads, so this is the same flag the Contacts app
     * sets — nothing dialer-local.
     */
    private fun toggleFavorite(contact: Contact?, isFavorite: Boolean) {
        if (contact == null) {
            return
        }

        val numbers = contact.phoneNumbers
        if (isFavorite || numbers.size < 2 || numbers.any { it.isPrimary }) {
            setFavorite(contact, isFavorite)
            return
        }

        // More than one number and none of them marked as the default to call. The Favorites grid
        // dials on a tap without asking which — a question nobody can answer while driving — so it
        // gets asked here, once, at the moment the contact becomes a favourite.
        val items = numbers.mapIndexed { index, number ->
            val label = activity.getPhoneNumberTypeText(number.type, number.label)
            RadioItem(index, if (label.isEmpty()) number.value else "${number.value}  ($label)")
        }

        RadioGroupDialog(activity, ArrayList(items), titleId = R.string.which_number_to_call) { chosen ->
            val number = numbers[chosen as Int]
            ensureBackgroundThread {
                activity.setDefaultPhoneNumber(contact, number.value)
                number.isPrimary = true
            }

            setFavorite(contact, isFavorite = false)
        }
    }

    private fun setFavorite(contact: Contact, isFavorite: Boolean) {
        ensureBackgroundThread {
            val contacts = arrayListOf(contact)
            try {
                ContactsHelper(activity).apply {
                    if (isFavorite) removeFavorites(contacts) else addFavorites(contacts)
                }
            } catch (e: SecurityException) {
                activity.runOnUiThread { activity.showErrorToast(e) }
                return@ensureBackgroundThread
            }

            contact.starred = if (isFavorite) 0 else 1
            activity.runOnUiThread {
                activity.toast(if (isFavorite) R.string.removed_from_favorites else R.string.added_to_favorites)
                (activity as? MainActivity)?.refreshFragments()
            }
        }
    }

    private fun findContactByCall(recentCall: RecentCall): Contact? {
        return (activity as MainActivity).cachedContacts.find { it.name == recentCall.name && it.doesHavePhoneNumber(recentCall.phoneNumber) }
    }

    private fun launchContactDetailsIntent(contact: Contact?) {
        if (contact != null) {
            activity.startContactDetailsIntent(contact)
        }
    }

    /** This caller's own decline-message replies — the same editor as the 白い熊 電話 UI page. */
    private fun editDeclineMessages(call: RecentCall) {
        finishActMode()
        val name = findContactByCall(call)?.getNameToDisplay() ?: call.name.takeIf { it != call.phoneNumber }
        DeclineMessagesEditor.showList(activity, call.phoneNumber, name)
    }

    private fun launchEditContactIntent(contact: Contact?) {
        if (contact != null) {
            activity.startEditContactIntent(contact)
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun updateItems(newItems: List<CallLogItem>, highlightText: String = "") {
        if (textToHighlight != highlightText) {
            textToHighlight = highlightText
            submitList(newItems) {
                recyclerView.post {
                    notifyDataSetChanged()
                }
            }
            finishActMode()
        } else {
            submitList(newItems)
        }
    }

    private fun getSelectedItems() = currentList.filterIsInstance<RecentCall>()
        .filter { selectedKeys.contains(it.getItemId()) }

    private fun getSelectedPhoneNumber() = getSelectedItems().firstOrNull()?.phoneNumber

    private fun getSelectedName() = getSelectedItems().firstOrNull()?.name

    private fun showPopupMenu(view: View, call: RecentCall) {
        finishActMode()
        // Our own popup theme, not commons' — see PopupMenuTheme in styles.xml. The surface is always
        // the dark (black) one; the fork has no light look to switch to.
        val contextTheme = ContextThemeWrapper(activity, R.style.PopupMenuTheme)
        val contact = findContactByCall(call)
        val isFavorite = contact?.starred == 1
        val selectedNumber = "tel:${call.phoneNumber}"

        PopupMenu(contextTheme, view, Gravity.END).apply {
            inflate(R.menu.menu_recent_item_options)
            menu.apply {
                val areMultipleSIMsAvailable = activity.areMultipleSIMsAvailable()
                findItem(R.id.cab_call).isVisible = !areMultipleSIMsAvailable && !call.isUnknownNumber
                findItem(R.id.cab_call_sim_1).isVisible = areMultipleSIMsAvailable && !call.isUnknownNumber
                findItem(R.id.cab_call_sim_2).isVisible = areMultipleSIMsAvailable && !call.isUnknownNumber
                findItem(R.id.cab_send_sms).isVisible = !call.isUnknownNumber
                findItem(R.id.cab_view_details).isVisible = contact != null && !call.isUnknownNumber
                // only a saved contact can be edited; a bare number has no contact to open
                findItem(R.id.cab_edit_contact).isVisible = contact != null && !call.isUnknownNumber
                // only a saved contact can be starred; a bare number has nothing to star
                findItem(R.id.cab_toggle_favorite).isVisible = contact != null && !call.isUnknownNumber
                findItem(R.id.cab_toggle_favorite).title = activity.getString(
                    if (isFavorite) {
                        org.fossify.commons.R.string.remove_from_favorites
                    } else {
                        org.fossify.commons.R.string.add_to_favorites
                    }
                )
                findItem(R.id.cab_add_number).isVisible = !call.isUnknownNumber
                findItem(R.id.cab_copy_number).isVisible = !call.isUnknownNumber
                findItem(R.id.cab_show_call_details).isVisible = !call.isUnknownNumber
                findItem(R.id.cab_block_number).title = activity.getString(R.string.block_number)
                findItem(R.id.cab_block_number).isVisible = isNougatPlus() && !call.isUnknownNumber
                findItem(R.id.cab_remove_default_sim).isVisible = (activity.config.getCustomSIM(selectedNumber) ?: "") != "" && !call.isUnknownNumber
                findItem(R.id.cab_decline_messages).isVisible = !call.isUnknownNumber
                colorItemTitles(activity.themeColor(ThemeSlot.MENU_TEXT))
            }

            setOnMenuItemClickListener { item ->
                val callId = call.id
                when (item.itemId) {
                    R.id.cab_call -> {
                        executeItemMenuOperation(callId) {
                            callContact()
                        }
                    }

                    R.id.cab_call_sim_1 -> {
                        executeItemMenuOperation(callId) {
                            callContact(true)
                        }
                    }

                    R.id.cab_call_sim_2 -> {
                        executeItemMenuOperation(callId) {
                            callContact(false)
                        }
                    }

                    R.id.cab_send_sms -> {
                        executeItemMenuOperation(callId) {
                            sendSMS()
                        }
                    }

                    R.id.cab_toggle_favorite -> toggleFavorite(contact, isFavorite)

                    R.id.cab_view_details -> {
                        executeItemMenuOperation(callId) {
                            launchContactDetailsIntent(contact)
                        }
                    }

                    R.id.cab_edit_contact -> {
                        executeItemMenuOperation(callId) {
                            launchEditContactIntent(contact)
                        }
                    }

                    R.id.cab_add_number -> {
                        executeItemMenuOperation(callId) {
                            addNumberToContact()
                        }
                    }

                    R.id.cab_show_call_details -> {
                        executeItemMenuOperation(callId) {
                            showCallDetails()
                        }
                    }

                    R.id.cab_block_number -> {
                        selectedKeys.add(callId)
                        askConfirmBlock()
                    }

                    R.id.cab_remove -> {
                        selectedKeys.add(callId)
                        askConfirmRemove()
                    }

                    R.id.cab_copy_number -> {
                        executeItemMenuOperation(callId) {
                            copyNumber()
                        }
                    }

                    R.id.cab_remove_default_sim -> {
                        executeItemMenuOperation(callId) {
                            removeDefaultSIM()
                        }
                    }

                    R.id.cab_decline_messages -> editDeclineMessages(call)
                }
                true
            }
            // full-width pills, shown so the menu never scrolls while the screen has room
            MenuPills.show(this, contextTheme, view, Gravity.END)
        }
    }

    private fun executeItemMenuOperation(callId: Int, callback: () -> Unit) {
        selectedKeys.add(callId)
        callback()
        selectedKeys.remove(callId)
    }

    private inner class RecentCallViewHolder(val binding: ItemRecentCallBinding) : ViewHolder(binding.root) {
        // A tap on a row's own button while rows are being selected selects the row, like any other tap
        private fun rowAction(call: RecentCall, action: () -> Unit) {
            if (actModeCallback.isSelectable) viewClicked(call) else action()
        }

        fun bind(call: RecentCall) = bindView(
            item = call,
            allowSingleClick = refreshItemsListener != null && !call.isUnknownNumber,
            allowLongClick = refreshItemsListener != null && !call.isUnknownNumber
        ) { _, _ ->
            binding.apply {
                root.setupViewBackground(activity)

                val currentFontSize = fontSize
                itemRecentsHolder.isSelected = selectedKeys.contains(call.id)
                val matchingContact = findContactByCall(call)
                val name = matchingContact?.getNameToDisplay() ?: call.name
                val formatPhoneNumbers = activity.config.formatPhoneNumbers
                var nameToShow = if (name == call.phoneNumber && formatPhoneNumbers) {
                    SpannableString(name.formatPhoneNumber(callLogRegion))
                } else {
                    SpannableString(name)
                }
                val shouldShowDuration = call.type != Calls.MISSED_TYPE && call.type != Calls.REJECTED_TYPE && call.duration > 0

                if (refreshItemsListener == null) {
                    // show specific number at "Show call details" dialog too
                    val typePart = call.specificType
                        .takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()

                    val numPart = call.specificNumber
                        .takeIf { it.isNotBlank() }
                        ?.let { if (formatPhoneNumbers) it.formatPhoneNumber(callLogRegion) else it }
                        ?.let { ", $it" }
                        .orEmpty()

                    nameToShow = SpannableString("$name$typePart$numPart")
                }

                if (call.groupedCalls != null) {
                    nameToShow = SpannableString("$nameToShow (${call.groupedCalls.size})")
                }

                if (textToHighlight.isNotEmpty() && nameToShow.contains(textToHighlight, true)) {
                    nameToShow = SpannableString(nameToShow.toString().highlightTextPart(textToHighlight, properPrimaryColor))
                }

                itemRecentsName.apply {
                    text = nameToShow
                    setTextColor(nameColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_NAME)
                    isSelected = true
                }

                // Line 2: the number this call used and the contact's label for it. Only where there is
                // a contact — for a bare number line 1 already is the number.
                val hasContact = !call.isUnknownNumber && name != call.phoneNumber
                val origin = activity.numberOrigin(call.phoneNumber, isContact = hasContact)
                val numberLine = when {
                    refreshItemsListener == null -> ""
                    hasContact -> numberWithLabel(call, matchingContact, formatPhoneNumbers)
                    // a number alone is on line 1 already; here stands where it is from
                    else -> origin.place
                }

                itemRecentsSpam.showSpamMark(origin.spam)
                itemRecentsNameFlag.showFlag(if (hasContact) 0 else origin.flag, itemRecentsName)

                itemRecentsNumber.apply {
                    val shown = if (textToHighlight.isNotEmpty() && numberLine.contains(textToHighlight, true)) {
                        numberLine.highlightTextPart(textToHighlight, properPrimaryColor)
                    } else {
                        SpannableString(numberLine)
                    }
                    // the label after the “·” keeps its own colour; the number before it is the paler one
                    val labelStart = if (hasContact) numberLine.indexOf(NUMBER_LABEL_SEPARATOR) else -1
                    if (labelStart >= 0) {
                        shown.setSpan(
                            ForegroundColorSpan(numberLabelColor),
                            labelStart + NUMBER_LABEL_SEPARATOR.length,
                            numberLine.length,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                    text = shown
                    setTextColor(numberColor)
                    // a quieter line than the name above and the time below, unless given a size of its own
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize * NUMBER_LINE_FONT_SCALE)
                    applyThemeFont(ThemeSlot.CALL_LOG_NUMBER)
                    // In the list the line keeps its height even when empty: the row's three actions
                    // live on it and are as tall as it
                    visibility = when {
                        numberLine.isNotEmpty() -> View.VISIBLE
                        showOverflowMenu -> View.INVISIBLE
                        else -> View.GONE
                    }
                }
                itemRecentsNumberFlag.showFlag(if (hasContact && numberLine.isNotEmpty()) origin.flag else 0, itemRecentsNumber)

                itemRecentsDateTime.apply {
                    text = if (refreshItemsListener == null) {
                        if (context.config.useImperialDate) {
                            "${call.startTS.toImperialDateString()} ${call.startTS.formatCallTime(context)}"
                        } else {
                            call.startTS.formatDateOrTime(context, hideTimeOnOtherDays = false, showCurrentYear = false, hideTodaysDate = false)
                        }
                    } else {
                        call.startTS.formatCallTime(activity)
                    }

                    // the time takes its arrow's colour for the calls that have a say: one we missed,
                    // one we placed, and one we placed in vain
                    setTextColor(
                        when {
                            call.type == Calls.MISSED_TYPE -> missedCallColor
                            // an incoming call that was answered: the colour of the duration standing
                            // right after it, so the line is one colour (白い熊, 2026-11-19; 臨電話 does the same)
                            call.type != Calls.OUTGOING_TYPE && call.duration > 0 -> durationColor
                            call.type != Calls.OUTGOING_TYPE -> dateColor
                            call.duration > 0 -> outgoingIconColor
                            else -> unansweredColor
                        }
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_DATE)
                }

                itemRecentsDateTimeDurationSeparator.apply {
                    text = "·"
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize)
                    setTextColor(durationColor)
                    beVisibleIf(shouldShowDuration)
                }

                itemRecentsDuration.apply {
                    text = call.duration.formatCallDuration(context)
                    setTextColor(durationColor)
                    beVisibleIf(shouldShowDuration)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_DURATION)
                    if (!showOverflowMenu) {
                        itemRecentsDuration.setPadding(0, 0, durationPadding, 0)
                    }
                }

                itemRecentsLocation.apply {
                    // the locale still picks the LANGUAGE the place name is written in; the region a
                    // bare national number is read against comes from the SIM, never from the locale
                    val locale = Locale.getDefault()
                    val defaultCountryCode = callLogRegion
                    val phoneNumber = try {
                        phoneNumberUtilInstance
                            .parse(call.phoneNumber, defaultCountryCode)
                    } catch (_: NumberParseException) {
                        null
                    }

                    val location = if (phoneNumber != null) {
                        phoneNumberOfflineGeocoderInstance
                            .getDescriptionForNumber(phoneNumber, locale, defaultCountryCode)
                    } else {
                        null
                    }

                    val isForeign = origin.country.isNotEmpty()
                    text = if (isForeign) origin.country else location
                    setTextColor(countryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, currentFontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_COUNTRY)
                    // a side note to the time beside it, so smaller than it; a still smaller size set on the UI page stands
                    val largest = itemRecentsDateTime.textSize * COUNTRY_FONT_SCALE
                    if (textSize > largest) setTextSize(TypedValue.COMPLEX_UNIT_PX, largest)
                    // a foreign number alone has its country on line 2
                    beVisibleIf(
                        if (isForeign) hasContact || refreshItemsListener == null else phoneNumber != null
                                && phoneNumber.countryCodeSource != Phonenumber.PhoneNumber.CountryCodeSource.FROM_DEFAULT_COUNTRY
                                && (location != locale.displayCountry || matchingContact == null)
                    )
                }

                // The badge says which SIM the call went over, so it does not depend on which SIMs
                // are in the phone now. It is drawn from the call's stamp — the badge as it was then —
                // and only for a call without one from the SIM and the colours of today.
                val stamp = call.stamp?.takeIf { it.digit > 0 }
                val hasBadge = stamp != null || call.simID != -1
                itemRecentsSimImage.beVisibleIf(hasBadge)
                itemRecentsSimId.beVisibleIf(hasBadge)
                itemRecentsSimTouch.beVisibleIf(hasBadge)
                if (hasBadge) {
                    itemRecentsSimImage.applyColorFilter(stamp?.color ?: call.simColor)
                    itemRecentsSimId.setTextColor(stamp?.textColor ?: simTextColor)
                    itemRecentsSimId.setTypeface(null, stamp?.let { if (it.bold) Typeface.BOLD else Typeface.NORMAL } ?: simTextStyle)
                    // as big as 臨電話 draws its 臨N: 85 % of the size of the time beside it
                    itemRecentsSimId.setTextSize(TypedValue.COMPLEX_UNIT_PX, itemRecentsDateTime.textSize * SIM_TEXT_SCALE)
                    itemRecentsSimId.text = (stamp?.digit ?: call.simID).toString()
                    itemRecentsSimTouch.setOnClickListener { SimBadgeDialog(activity, call) }
                }

                if (call.isUnknownNumber || name == call.phoneNumber) {
                    // hidden caller, or a visible number not saved as a contact
                    itemRecentsImage.setImageResource(R.drawable.ic_unknown_contact)
                } else {
                    SimpleContactsHelper(root.context).loadContactImage(call.photoUri, itemRecentsImage, call.name)
                }

                itemRecentsImage.apply {
                    if (profileIconClick != null) {
                        background = context.circleRippleDrawable()

                        setOnClickListener {
                            if (!actModeCallback.isSelectable) {
                                profileIconClick.invoke(call)
                            } else {
                                viewClicked(call)
                            }
                        }
                        setOnLongClickListener {
                            viewLongClicked()
                            true
                        }
                    }
                }

                val drawable = when (call.type) {
                    Calls.OUTGOING_TYPE -> if (call.duration > 0) outgoingCallIcon else unansweredCallIcon
                    Calls.MISSED_TYPE -> incomingMissedCallIcon
                    else -> incomingCallIcon
                }

                itemRecentsType.setImageDrawable(drawable)

                overflowMenuIcon.beVisibleIf(showOverflowMenu)
                overflowMenuIcon.drawable.apply {
                    mutate()
                    setTint(activity.themeColor(ThemeSlot.CALL_LOG_OVERFLOW))
                }

                overflowMenuIcon.setOnClickListener {
                    showPopupMenu(overflowMenuAnchor, call)
                }

                // ☎ and ✉ sit before the ⋮ and go wherever it goes; a hidden number can take neither
                val showActions = showOverflowMenu && !call.isUnknownNumber
                itemRecentsMessage.apply {
                    beVisibleIf(showActions)
                    applyColorFilter(messageActionColor)
                    setOnClickListener { rowAction(call) { activity.openMessages(call.phoneNumber) } }
                }

                itemRecentsCall.apply {
                    beVisibleIf(showActions)
                    applyColorFilter(callActionColor)
                    setOnClickListener { rowAction(call) { callBack(call, name) } }
                }
            }
        }
    }

    /** Calls back on the SIM the row's call used; a call with no SIM on record goes the usual way. */
    private fun callBack(call: RecentCall, name: String) {
        if (areMultipleSIMsAvailable && (call.simID == 1 || call.simID == 2)) {
            activity.callContactWithSimWithConfirmationCheck(call.phoneNumber, name, useMainSIM = call.simID == 1)
        } else {
            (activity as SimpleActivity).startCallWithConfirmationCheck(call.phoneNumber, name)
        }
    }

    // "+420 735 160 301 · 携帯": the number as the call log has it, and what the contact files it under
    private fun numberWithLabel(call: RecentCall, contact: Contact?, formatNumbers: Boolean): String {
        val number = call.specificNumber.ifBlank { call.phoneNumber }
        val shown = if (formatNumbers) number.formatPhoneNumber(callLogRegion) else number
        val label = call.specificType.ifBlank {
            val normalized = call.phoneNumber.normalizePhoneNumber()
            contact?.phoneNumbers
                ?.firstOrNull { PhoneNumberUtils.compare(it.normalizedNumber.normalizePhoneNumber(), normalized) }
                ?.let { activity.getPhoneNumberTypeText(it.type, it.label) }
                .orEmpty()
        }

        return if (label.isBlank()) shown else "$shown$NUMBER_LABEL_SEPARATOR$label"
    }

    private fun applyLine(view: View, color: Int, thicknessDp: Int) {
        if (thicknessDp <= 0) {
            view.beGone()
        } else {
            view.beVisible()
            view.setBackgroundColor(color)
            val params = view.layoutParams
            params.height = (thicknessDp * view.resources.displayMetrics.density).toInt()
            view.layoutParams = params
        }
    }

    private inner class RecentCallDateViewHolder(val binding: ItemRecentsDateBinding) : ViewHolder(binding.root) {
        fun bind(date: CallLogItem.Date) {
            applyLine(binding.dayDivider, dayDividerColor, dayDividerThicknessDp)
            applyLine(binding.dateUnderline, dateUnderlineColor, dateUnderlineThicknessDp)
            binding.dateTextView.apply {
                setTextColor(dayDateColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize * DAY_HEADER_FONT_SCALE)
                applyThemeFont(ThemeSlot.CALL_LOG_DAY_DATE)

                val now = DateTime.now()
                text = when (date.dayCode) {
                    now.millis.getDayCode() -> activity.getString(R.string.today)
                    now.minusDays(1).millis.getDayCode() -> activity.getString(R.string.yesterday)
                    else -> if (activity.config.useImperialDate) {
                        date.timestamp.toImperialDateString()
                    } else {
                        date.timestamp.formatDateOrTime(
                            context = activity,
                            hideTimeOnOtherDays = true,
                            showCurrentYear = false
                        )
                    }
                }
            }
        }
    }

    // The label that separates the matching contacts from the calls above them. Drawn with the call
    // log's own day-separator layout, so the two headings look like one list.
    private inner class ContactsHeaderViewHolder(val binding: ItemRecentsDateBinding) : ViewHolder(binding.root) {
        fun bind() {
            applyLine(binding.dayDivider, dayDividerColor, dayDividerThicknessDp)
            applyLine(binding.dateUnderline, dateUnderlineColor, dateUnderlineThicknessDp)
            binding.dateTextView.apply {
                setTextColor(dayDateColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize * DAY_HEADER_FONT_SCALE)
                applyThemeFont(ThemeSlot.CALL_LOG_DAY_DATE)
                text = activity.getString(R.string.contacts_tab)
            }
        }
    }

    private inner class ContactSuggestionViewHolder(val binding: ItemDialpadContactBinding) : ViewHolder(binding.root) {
        fun bind(item: CallLogItem.ContactSuggestion) {
            binding.apply {
                root.setupViewBackground(activity)
                root.setOnClickListener { itemClick(item) }
                applyLine(itemDialpadContactDivider, callDividerColor, callDividerThicknessDp)

                val name = item.contact.getNameToDisplay()
                val number = if (activity.config.formatPhoneNumbers) {
                    item.number.formatPhoneNumber(callLogRegion)
                } else {
                    item.number
                }

                itemDialpadContactName.apply {
                    text = name.highlightTextPart(textToHighlight, properPrimaryColor)
                    setTextColor(nameColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_NAME)
                }

                itemDialpadContactNumber.apply {
                    text = number.highlightTextPart(textToHighlight, properPrimaryColor)
                    setTextColor(subtitleColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize)
                    applyThemeFont(ThemeSlot.CALL_LOG_SUBTITLE)
                }

                SimpleContactsHelper(root.context)
                    .loadContactImage(item.contact.photoUri, itemDialpadContactImage, name)
            }
        }
    }

    companion object {
        private const val VIEW_TYPE_DATE = 0
        private const val VIEW_TYPE_CALL = 1
        private const val VIEW_TYPE_CONTACTS_HEADER = 2
        private const val VIEW_TYPE_CONTACT = 3
        const val DAY_HEADER_FONT_SCALE = 0.76f
        const val NUMBER_LINE_FONT_SCALE = 0.78f
        private const val SIM_TEXT_SCALE = 0.85f
        private const val COUNTRY_FONT_SCALE = 0.65f
        private const val NUMBER_LABEL_SEPARATOR = " · "
    }
}

class RecentCallsDiffCallback : DiffUtil.ItemCallback<CallLogItem>() {

    override fun areItemsTheSame(oldItem: CallLogItem, newItem: CallLogItem) = oldItem.getItemId() == newItem.getItemId()

    override fun areContentsTheSame(oldItem: CallLogItem, newItem: CallLogItem): Boolean {
        return when {
            oldItem is CallLogItem.Date && newItem is CallLogItem.Date -> oldItem.timestamp == newItem.timestamp && oldItem.dayCode == newItem.dayCode
            oldItem is CallLogItem.ContactsHeader && newItem is CallLogItem.ContactsHeader -> true
            oldItem is CallLogItem.ContactSuggestion && newItem is CallLogItem.ContactSuggestion -> {
                oldItem.number == newItem.number &&
                        oldItem.contact.getNameToDisplay() == newItem.contact.getNameToDisplay() &&
                        oldItem.contact.photoUri == newItem.contact.photoUri
            }

            oldItem is RecentCall && newItem is RecentCall -> {
                oldItem.phoneNumber == newItem.phoneNumber &&
                        oldItem.name == newItem.name &&
                        oldItem.photoUri == newItem.photoUri &&
                        oldItem.startTS == newItem.startTS &&
                        oldItem.duration == newItem.duration &&
                        oldItem.type == newItem.type &&
                        oldItem.simID == newItem.simID &&
                        oldItem.stamp == newItem.stamp &&
                        oldItem.specificNumber == newItem.specificNumber &&
                        oldItem.specificType == newItem.specificType &&
                        oldItem.isUnknownNumber == newItem.isUnknownNumber &&
                        oldItem.groupedCalls?.size == newItem.groupedCalls?.size
            }

            else -> false
        }
    }
}
