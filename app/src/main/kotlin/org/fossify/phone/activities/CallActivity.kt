package org.fossify.phone.activities

import org.fossify.commons.extensions.circleDrawable
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import org.fossify.phone.views.applyDialpadKeyTextRoles
import org.fossify.phone.extensions.asPill
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.os.postDelayed
import androidx.core.view.children
import androidx.core.view.setPadding
import androidx.core.view.updateLayoutParams
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.SimpleListItem
import org.fossify.phone.R
import org.fossify.phone.databinding.ActivityCallBinding
import org.fossify.phone.dialogs.DeclineMessageViews
import org.fossify.phone.dialogs.DynamicBottomSheetChooserDialog
import org.fossify.phone.extensions.*
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.helpers.*
import org.fossify.phone.models.AudioRoute
import org.fossify.phone.models.CallContact
import org.fossify.phone.models.SIMAccount
import org.fossify.phone.views.CallButtonView
import org.fossify.phone.views.CallScreenLayout
import org.fossify.phone.views.applyDialpadKeyBackgrounds
import kotlin.math.max
import kotlin.math.min

// The largest side a caller's picture is decoded at; the arrangement scales it to the screen
private const val POSTER_MAX_PX = 2048
private const val STAND_IN_INSET = 0.2f
private const val POSTER_SHADOW_DP = 4f

// The dialpad comes up by this part of its height, so that it does not slide over End
private const val DIALPAD_SLIDE_PART = 6f

class CallActivity : SimpleActivity() {
    companion object {
        fun getStartIntent(context: Context): Intent {
            val openAppIntent = Intent(context, CallActivity::class.java)
            openAppIntent.flags = Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            return openAppIntent
        }

        /** The call screen, opened straight on the decline-message picker (the notification's Message). */
        fun getDeclineMessageIntent(context: Context): Intent =
            getStartIntent(context).putExtra(OPEN_DECLINE_PICKER, true)

        private const val OPEN_DECLINE_PICKER = "open_decline_picker"

        // the decline picker's list never covers more of the screen than this — the keyboard and
        // the compose box need the rest
        private const val DECLINE_PICKER_MAX_HEIGHT = 0.45f

        // long enough to notice the bar and react, short enough that the screen does not linger
        private const val BLOCK_UNDO_TIMEOUT_MS = 6000L

        /** Whether the call screen is up — CallService shows the loud notification when it is not. */
        var isShown = false
            private set
    }

    private val binding by viewBinding(ActivityCallBinding::inflate)

    private var isSpeakerOn = false
    private var isMicrophoneOff = false
    private var isCallEnded = false
    private var callContact: CallContact? = null
    private val onlineLookupListener: () -> Unit = { runOnUiThread { updateNumberOrigin() } }
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var screenOnWakeLock: PowerManager.WakeLock? = null
    private var callDuration = 0
    private val callDurationHandler = Handler(Looper.getMainLooper())
    private var dragDownX = 0f
    private var stopAnimation = false
    private var dialpadHeight = 0f
    private var canAddCall = false
    private var canManageConference = false
    private var toneGeneratorHelper: ToneGeneratorHelper? = null
    private var consumedVolumeKeyDownTime = 0L
    private var blockedNumber: String? = null
    private var isBlockingCaller = false
    private val blockUndoHandler = Handler(Looper.getMainLooper())

    // decline with a message: the open picker, "open it once the call rings" (the notification's
    // Message action), and the finish held back while "save this message?" is up
    private var declineDialog: AlertDialog? = null
    private var openDeclineOnRinging = false
    private var isSavingDeclineMessage = false

    private var audioRouteChooserDialog: DynamicBottomSheetChooserDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Upright on the folded screen, as a phone at the ear is; the unfolded one has room for both
        requestedOrientation = if (resources.configuration.smallestScreenWidthDp >= CallScreenLayout.WIDE_DP) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        setContentView(binding.root)

        if (CallManager.getPhoneState() == NoCall) {
            finish()
            return
        }

        setupEdgeToEdge(
            // the picture runs under the bars; only what is read or tapped keeps clear of them
            padTopSystem = listOf(binding.onHoldStatusHolder),
            padBottomSystem = listOf(binding.callControls),
            moveBottomSystem = listOf(binding.blockUndoBar),
        )

        updateTextColors(binding.callHolder)
        applyCallScreenRoles()
        toneGeneratorHelper = ToneGeneratorHelper(this, MIN_DTMF_TONE_LENGTH_MS)
        initButtons()
        setupSilenceButton()
        setupBlockButton()
        setupDeclineMessageButton()
        setupBlockUndoBar()
        takeDeclinePickerRequest(intent)
        audioManager.mode = AudioManager.MODE_IN_CALL
        addLockScreenFlags()
        CallManager.addListener(callCallback)
        updateCallContactInfo(CallManager.getPrimaryCall())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeDeclinePickerRequest(intent)
        updateState()
    }

    override fun onStart() {
        super.onStart()
        isShown = true
        OnlineLookup.addListener(onlineLookupListener)
    }

    override fun onStop() {
        super.onStop()
        isShown = false
        OnlineLookup.removeListener(onlineLookupListener)
    }

    override fun onResume() {
        super.onResume()
        updateState()
    }

    override fun onDestroy() {
        super.onDestroy()
        CallManager.removeListener(callCallback)
        disableProximitySensor()
        blockUndoHandler.removeCallbacksAndMessages(null)

        if (screenOnWakeLock?.isHeld == true) {
            screenOnWakeLock!!.release()
        }
    }

    override fun onBackPressedCompat(): Boolean {
        if (binding.dialpadWrapper.isVisible()) {
            hideDialpad()
            return true
        }

        if (isBlockingCaller) {
            dismissBlockUndoBar()
            return true
        }

        val callState = CallManager.getState()
        if (callState == Call.STATE_CONNECTING || callState == Call.STATE_DIALING) {
            toast(R.string.call_is_being_connected)
            // Allow user to go back but show toast - they can return to call via notification
            return false
        }

        // Allow minimizing active call - user can return via notification
        return false
    }

    private fun initButtons() = binding.apply {
        if (config.disableSwipeToAnswer) {
            callDraggable.beGone()
            callDraggableBackground.beGone()
            callLeftArrow.beGone()
            callRightArrow.beGone()

            callDecline.setOnClickListener {
                endCall()
            }

            callAccept.setOnClickListener {
                acceptCall()
            }
        } else {
            // targets of the handle then, not buttons
            callDecline.isClickable = false
            callAccept.isClickable = false
            handleSwipe()
        }

        callToggleMicrophone.setOnClickListener {
            toggleMicrophone()
        }

        callToggleSpeaker.setOnClickListener {
            changeCallAudioRoute()
        }

        callDialpad.setOnClickListener {
            toggleDialpadVisibility()
        }

        dialpadClose.setOnClickListener {
            hideDialpad()
        }

        callToggleHold.setOnClickListener {
            toggleHold()
        }

        callMore.setOnClickListener {
            showMoreMenu()
        }

        callAcceptSpeaker.setOnClickListener {
            CallManager.acceptOnSpeaker()
        }

        callSwap.setOnClickListener {
            CallManager.swap()
        }

        callMerge.setOnClickListener {
            CallManager.merge()
        }

        callEnd.setOnClickListener {
            endCall()
        }

        dialpadInclude.apply {
            setupDialpadKey(dialpad0Holder, '0')
            setupDialpadKey(dialpad1Holder, '1')
            setupDialpadKey(dialpad2Holder, '2')
            setupDialpadKey(dialpad3Holder, '3')
            setupDialpadKey(dialpad4Holder, '4')
            setupDialpadKey(dialpad5Holder, '5')
            setupDialpadKey(dialpad6Holder, '6')
            setupDialpadKey(dialpad7Holder, '7')
            setupDialpadKey(dialpad8Holder, '8')
            setupDialpadKey(dialpad9Holder, '9')
            setupDialpadKey(dialpadAsteriskHolder, '*')
            setupDialpadKey(dialpadHashtagHolder, '#')

            applyDialpadKeyBackgrounds(
                arrayOf(
                    dialpad0Holder,
                    dialpad1Holder,
                    dialpad2Holder,
                    dialpad3Holder,
                    dialpad4Holder,
                    dialpad5Holder,
                    dialpad6Holder,
                    dialpad7Holder,
                    dialpad8Holder,
                    dialpad9Holder,
                    dialpadPlusHolder,
                    dialpadAsteriskHolder,
                    dialpadHashtagHolder
                )
            )

            dialpadClearChar.setOnClickListener { clearChar(it) }
            dialpadClearChar.setOnLongClickListener { clearInput() }
        }

        dialpadWrapper.setBackgroundColor(themeColor(ThemeSlot.CALL_DIALPAD_GROUND))

        arrayOf(dialpadClose, dialpadClearChar).forEach {
            it.applyColorFilter(themeColor(ThemeSlot.CALL_ICON))
        }

        controlButtons().forEach { button ->
            button.setOnLongClickListener {
                if (!button.contentDescription.isNullOrEmpty()) {
                    toast(button.contentDescription.toString())
                }
                true
            }
        }

        callSimId.setTextColor(simTextColor())
        callSimId.setTypeface(null, simTextStyle())
        dialpadInput.disableKeyboard()

        dialpadWrapper.onGlobalLayout {
            dialpadHeight = dialpadWrapper.height.toFloat()
        }
    }

    private fun controlButtons() = binding.run {
        listOf(callToggleMicrophone, callToggleSpeaker, callDialpad, callToggleHold, callSwap, callMerge, callMore)
    }

    /** What the seven controls have no room for: another call, and the calls of a conference. */
    private fun showMoreMenu() {
        val themed = ContextThemeWrapper(this, R.style.PopupMenuTheme)
        PopupMenu(themed, binding.callMore, Gravity.END).apply {
            inflate(R.menu.menu_call_more)
            menu.findItem(R.id.call_more_add).isVisible = canAddCall
            menu.findItem(R.id.call_more_manage).isVisible = canManageConference
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.call_more_add -> startActivity(
                        Intent(applicationContext, DialpadActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                    )

                    R.id.call_more_manage ->
                        startActivity(Intent(this@CallActivity, ConferenceActivity::class.java))
                }
                true
            }
            MenuPills.show(this, themed, binding.callMore, Gravity.END)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun handleSwipe() = binding.apply {
        var minDragX = 0f
        var maxDragX = 0f
        var initialDraggableX = 0f
        var initialLeftArrowX = 0f
        var initialRightArrowX = 0f
        var initialLeftArrowScaleX = 0f
        var initialLeftArrowScaleY = 0f
        var initialRightArrowScaleX = 0f
        var initialRightArrowScaleY = 0f
        var leftArrowTranslation = 0f
        var rightArrowTranslation = 0f

        // the handle is as large as the two buttons it is dragged to
        val handleSize = (themeDimenDp(ThemeDimen.CALL_DECISION_SIZE) * resources.displayMetrics.density).toInt()
        arrayOf(callDraggable, callDraggableBackground).forEach {
            it.updateLayoutParams {
                width = handleSize
                height = handleSize
            }
        }

        val isRtl = isRTLLayout
        callAccept.onGlobalLayout {
            // where the handle lies over a button: their columns are wider than the discs
            fun over(target: View) = target.left + (target.width - callDraggable.width) / 2f
            minDragX = over(if (isRtl) callAccept else callDecline)
            maxDragX = over(if (isRtl) callDecline else callAccept)

            initialDraggableX = callDraggable.left.toFloat()
            initialLeftArrowX = callLeftArrow.x
            initialRightArrowX = callRightArrow.x
            initialLeftArrowScaleX = callLeftArrow.scaleX
            initialLeftArrowScaleY = callLeftArrow.scaleY
            initialRightArrowScaleX = callRightArrow.scaleX
            initialRightArrowScaleY = callRightArrow.scaleY
            leftArrowTranslation = callDecline.x - callLeftArrow.x
            rightArrowTranslation = callAccept.x + callAccept.width - callRightArrow.width - callRightArrow.x

            if (isRtl) {
                callLeftArrow.setImageResource(R.drawable.ic_chevron_right_vector)
                callRightArrow.setImageResource(R.drawable.ic_chevron_left_vector)
            }

            callLeftArrow.applyColorFilter(themeColor(ThemeSlot.CALL_DECLINE))
            callRightArrow.applyColorFilter(themeColor(ThemeSlot.CALL_ACCEPT))

            startArrowAnimation(callLeftArrow, initialLeftArrowX, initialLeftArrowScaleX, initialLeftArrowScaleY, leftArrowTranslation)
            startArrowAnimation(callRightArrow, initialRightArrowX, initialRightArrowScaleX, initialRightArrowScaleY, rightArrowTranslation)
        }

        callDraggable.drawable.mutate().setTint(themeColor(ThemeSlot.CALL_DRAG_HANDLE))
        // the pulsing disc behind the handle (the layout fades it to 20 %)
        callDraggableBackground.setImageDrawable(circleDrawable(themeColor(ThemeSlot.CALL_DRAG_HANDLE)))

        var lock = false
        callDraggable.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragDownX = event.x
                    callDraggableBackground.animate().alpha(0f)
                    stopAnimation = true
                    callLeftArrow.animate().alpha(0f)
                    callRightArrow.animate().alpha(0f)
                    lock = false
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragDownX = 0f
                    callDraggable.animate().x(initialDraggableX).withEndAction {
                        callDraggableBackground.animate().alpha(0.2f)
                    }
                    callDraggable.setImageDrawable(getDrawable(R.drawable.ic_phone_down_vector))
                    callDraggable.drawable.mutate().setTint(themeColor(ThemeSlot.CALL_DRAG_HANDLE))
                    callLeftArrow.animate().alpha(1f)
                    callRightArrow.animate().alpha(1f)
                    stopAnimation = false
                    startArrowAnimation(callLeftArrow, initialLeftArrowX, initialLeftArrowScaleX, initialLeftArrowScaleY, leftArrowTranslation)
                    startArrowAnimation(callRightArrow, initialRightArrowX, initialRightArrowScaleX, initialRightArrowScaleY, rightArrowTranslation)
                }

                MotionEvent.ACTION_MOVE -> {
                    // from the screen into the row: the row does not begin at the screen's edge when unfolded
                    val row = IntArray(2)
                    (callDraggable.parent as View).getLocationOnScreen(row)
                    callDraggable.x = min(maxDragX, max(minDragX, event.rawX - row[0] - dragDownX))
                    when {
                        callDraggable.x >= maxDragX - 50f -> {
                            if (!lock) {
                                lock = true
                                callDraggable.performHapticFeedback()
                                if (isRtl) {
                                    endCall()
                                } else {
                                    acceptCall()
                                }
                            }
                        }

                        callDraggable.x <= minDragX + 50f -> {
                            if (!lock) {
                                lock = true
                                callDraggable.performHapticFeedback()
                                if (isRtl) {
                                    acceptCall()
                                } else {
                                    endCall()
                                }
                            }
                        }

                        callDraggable.x > initialDraggableX -> {
                            lock = false
                            callDraggable.setImageDrawable(dragHandleGlyph(accepting = !isRtl))
                        }

                        callDraggable.x <= initialDraggableX -> {
                            lock = false
                            callDraggable.setImageDrawable(dragHandleGlyph(accepting = isRtl))
                        }
                    }
                }
            }
            true
        }
    }

    private fun startArrowAnimation(arrow: ImageView, initialX: Float, initialScaleX: Float, initialScaleY: Float, translation: Float) {
        arrow.apply {
            alpha = 1f
            x = initialX
            scaleX = initialScaleX
            scaleY = initialScaleY
            animate()
                .alpha(0f)
                .translationX(translation)
                .scaleXBy(-0.5f)
                .scaleYBy(-0.5f)
                .setDuration(1000)
                .withEndAction {
                    if (!stopAnimation) {
                        startArrowAnimation(this, initialX, initialScaleX, initialScaleY, translation)
                    }
                }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDialpadKey(view: View, char: Char) {
        // The key has to be clickable, otherwise it never receives anything past ACTION_DOWN.
        view.isClickable = true
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> dialpadPressed(char)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dialpadReleased()
            }
            false
        }
    }

    private fun dialpadPressed(char: Char) {
        CallManager.pressKeypad(char)
        binding.dialpadInput.addCharacter(char)
        if (config.dialpadBeeps) {
            toneGeneratorHelper?.startTone(char)
        }
    }

    private fun dialpadReleased() {
        CallManager.releaseKeypad()
        if (config.dialpadBeeps) {
            toneGeneratorHelper?.stopTone()
        }
    }

    private fun changeCallAudioRoute() {
        val supportAudioRoutes = CallManager.getSupportedAudioRoutes()
        if (supportAudioRoutes.contains(AudioRoute.BLUETOOTH)) {
            createOrUpdateAudioRouteChooser(supportAudioRoutes)
        } else {
            val isSpeakerOn = !isSpeakerOn
            val newRoute = if (isSpeakerOn) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE
            CallManager.setAudioRoute(newRoute)
        }
    }

    private fun createOrUpdateAudioRouteChooser(routes: Array<AudioRoute>, create: Boolean = true) {
        val callAudioRoute = CallManager.getCallAudioRoute()
        val items = routes
            .sortedByDescending { it.route }
            .map {
                SimpleListItem(id = it.route, textRes = it.stringRes, imageRes = it.iconRes, selected = it == callAudioRoute)
            }
            .toTypedArray()

        if (audioRouteChooserDialog?.isVisible == true) {
            audioRouteChooserDialog?.updateChooserItems(items)
        } else if (create) {
            audioRouteChooserDialog = DynamicBottomSheetChooserDialog.createChooser(
                fragmentManager = supportFragmentManager,
                title = R.string.choose_audio_route,
                items = items
            ) {
                audioRouteChooserDialog = null
                CallManager.setAudioRoute(it.id)
            }
        }
    }

    private fun updateCallAudioState(route: AudioRoute?) {
        if (route != null) {
            isMicrophoneOff = audioManager.isMicrophoneMute
            updateMicrophoneButton()

            isSpeakerOn = route == AudioRoute.SPEAKER
            val supportedAudioRoutes = CallManager.getSupportedAudioRoutes()
            binding.callToggleSpeaker.apply {
                val bluetoothConnected = supportedAudioRoutes.contains(AudioRoute.BLUETOOTH)
                contentDescription = if (bluetoothConnected) {
                    getString(R.string.choose_audio_route)
                } else {
                    getString(if (isSpeakerOn) R.string.turn_speaker_off else R.string.turn_speaker_on)
                }
                // show speaker icon when a headset is connected, a headset icon maybe confusing to some
                if (route == AudioRoute.WIRED_HEADSET) {
                    setIcon(R.drawable.ic_volume_down_vector)
                } else {
                    setIcon(route.iconRes)
                }
            }
            toggleButtonColor(binding.callToggleSpeaker, enabled = route != AudioRoute.EARPIECE && route != AudioRoute.WIRED_HEADSET)
            createOrUpdateAudioRouteChooser(supportedAudioRoutes, create = false)

            if (isSpeakerOn) {
                disableProximitySensor()
            } else {
                enableProximitySensor()
            }
        }
    }

    private fun toggleMicrophone() {
        isMicrophoneOff = !isMicrophoneOff
        audioManager.isMicrophoneMute = isMicrophoneOff
        CallManager.inCallService?.setMuted(isMicrophoneOff)
        updateMicrophoneButton()
    }

    private fun updateMicrophoneButton() {
        toggleButtonColor(binding.callToggleMicrophone, isMicrophoneOff)
        binding.callToggleMicrophone.contentDescription = getString(if (isMicrophoneOff) R.string.turn_microphone_on else R.string.turn_microphone_off)
    }

    private fun toggleDialpadVisibility() {
        if (binding.dialpadWrapper.isVisible()) hideDialpad() else showDialpad()
    }

    /** The dialpad stands over the controls, in their pane when unfolded, and leaves End free beneath it. */
    private fun showDialpad() {
        val end = Rect(0, 0, binding.callEnd.width, binding.callEnd.height)
        binding.callHolder.offsetDescendantRectToMyCoords(binding.callEnd, end)
        binding.dialpadWrapper.apply {
            updateLayoutParams<ViewGroup.MarginLayoutParams> {
                width = binding.callScreen.paneWidth // 0 is "as wide as the screen" here
                bottomMargin = binding.callHolder.height - end.top +
                    resources.getDimensionPixelSize(R.dimen.medium_margin)
            }

            translationY = dialpadHeight / DIALPAD_SLIDE_PART
            alpha = 0f
            animate()
                .withStartAction { beVisible() }
                .withEndAction(null)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .setDuration(200L)
                .alpha(1f)
                .translationY(0f)
                .start()
        }

        // invisible, not gone: End must not move
        binding.callControlGrid.beInvisible()
    }

    private fun hideDialpad() {
        binding.dialpadWrapper.animate()
            .withStartAction(null)
            .withEndAction { binding.dialpadWrapper.beInvisible() }
            .setInterpolator(AccelerateDecelerateInterpolator())
            .setDuration(200L)
            .alpha(0f)
            .translationY(dialpadHeight / DIALPAD_SLIDE_PART)
            .start()

        binding.callControlGrid.beVisible()
    }

    private fun toggleHold() {
        updateHoldButton(CallManager.toggleHold())
    }

    private fun updateHoldButton(isOnHold: Boolean) = binding.apply {
        toggleButtonColor(callToggleHold, isOnHold)
        callToggleHold.contentDescription = getString(if (isOnHold) R.string.resume_call else R.string.hold_call)
        // one line says what the call is doing: "On hold" takes the place of the running time
        holdStatusLabel.beVisibleIf(isOnHold)
        callStatusLabel.beVisibleIf(!isOnHold)
    }

    private fun updateOtherPersonsInfo(avatarUri: String?) {
        if (callContact == null) {
            return
        }

        binding.apply {
            val (name, _, number) = callContact!!
            // a withheld caller ID gives the blocked-numbers provider nothing to store
            val canBlock = CallManager.getPrimaryCall().getRawNumber().isNotEmpty()
            callBlock.beVisibleIf(canBlock)
            // the same test decides the Message button: a withheld caller has no number to text
            callDeclineMessage.beVisibleIf(canBlock)
            callerDetails.showCallerDetails(callContact, getString(R.string.unknown_caller))
            updateNumberOrigin()

            shadeCallText()

            val isUnknown = name.isEmpty() || name == number
            if (isUnknown || avatarUri.isNullOrEmpty()) {
                showStandIn(isUnknown)
            } else {
                loadPoster(avatarUri)
            }
        }
    }

    /** The flag and country of a foreign number, and what was found online about a caller nobody here knows. */
    private fun updateNumberOrigin() = binding.apply {
        val contact = callContact ?: return@apply
        val isContact = contact.name.isNotEmpty() && contact.name != contact.number
        val origin = numberOrigin(CallManager.getPrimaryCall().getRawNumber(), isContact)
        callSpamMark.showSpamMark(origin.spam)
        callPlaceHolder.beVisibleIf(origin.place.isNotEmpty())
        callPlaceName.text = origin.place
        callPlaceFlag.showFlag(origin.flag, callPlaceName)
    }

    /** The text may stand on the faded end of a picture; a shadow in the ground's colour keeps it readable. */
    private fun shadeCallText() {
        val radius = POSTER_SHADOW_DP * resources.displayMetrics.density
        val ground = themeColor(ThemeSlot.BACKGROUND)
        val onTheirOwnGround = setOf(R.id.call_sim_id, R.id.call_spam_mark)
        fun shade(view: View) {
            when (view) {
                is TextView -> if (view.id !in onTheirOwnGround) view.setShadowLayer(radius, 0f, 0f, ground)
                is ViewGroup -> view.children.forEach(::shade)
            }
        }
        shade(binding.callText)
    }

    /** No picture: a round stand-in — for a hidden caller, or a number that is no contact, its own icon. */
    private fun showStandIn(isUnknown: Boolean) = binding.apply {
        callerPoster.setImageDrawable(null)
        callerPoster.beGone()
        callerAvatar.apply {
            if (isUnknown) {
                background = null
                clearColorFilter()
                setImageResource(R.drawable.ic_unknown_contact)
            } else {
                setImageDrawable(InsetDrawable(getDrawable(R.drawable.ic_person_vector), STAND_IN_INSET))
                applyColorFilter(themeColor(ThemeSlot.CALL_AVATAR_ICON))
                background = circleDrawable(themeColor(ThemeSlot.CALL_AVATAR_GROUND))
            }
            beVisible()
        }
    }

    /** The whole picture, uncropped. The poster has no size before it has a picture, so Glide is given one. */
    private fun loadPoster(uri: String) {
        if (isFinishing || isDestroyed) {
            return
        }

        Glide.with(this)
            .load(uri)
            .override(POSTER_MAX_PX)
            .downsample(DownsampleStrategy.CENTER_INSIDE)
            .into(object : CustomTarget<Drawable>() {
                override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                    binding.callerAvatar.beInvisible()
                    binding.callerPoster.setImageDrawable(resource)
                    binding.callerPoster.beVisible()
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    showStandIn(isUnknown = false)
                }

                override fun onLoadCleared(placeholder: Drawable?) = binding.callerPoster.setImageDrawable(null)
            })
    }

    private fun getContactNameOrNumber(contact: CallContact): String {
        return contact.name.ifEmpty {
            contact.number.ifEmpty {
                getString(R.string.unknown_caller)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkCalledSIMCard() {
        try {
            val simLabels = getAvailableSIMCardLabels()
            if (simLabels.size > 1) {
                val used = CallManager.getPrimaryCall()?.details?.accountHandle
                showSim(simLabels.firstOrNull { it.handle == used })
            }
        } catch (ignored: Exception) {
        }
    }

    private fun showSim(sim: SIMAccount?) = binding.apply {
        callSimHolder.beVisibleIf(sim != null)
        if (sim != null) {
            callSimId.text = sim.id.toString()
            callSimImage.applyColorFilter(sim.color)
            callSimId.setTextColor(simTextColor())
            callSimId.setTypeface(null, simTextStyle())
            // the account's label has our own number added in brackets; the badge's line does without
            callSimName.text = sim.label.removeSuffix(" (${sim.phoneNumber})")
        }
    }

    private fun updateCallState(call: Call) {
        val state = call.getStateCompat()
        when (state) {
            Call.STATE_RINGING -> callRinging()
            // a held call too: folding the phone recreates this screen in the middle of one
            Call.STATE_ACTIVE, Call.STATE_HOLDING -> callStarted()
            Call.STATE_DISCONNECTED -> endCall()
            Call.STATE_CONNECTING, Call.STATE_DIALING -> initOutgoingCallUI()
            Call.STATE_SELECT_PHONE_ACCOUNT -> showPhoneAccountPicker()
        }

        val statusTextId = when (state) {
            Call.STATE_RINGING -> R.string.is_calling
            Call.STATE_CONNECTING, Call.STATE_DIALING -> R.string.dialing
            else -> 0
        }

        if (statusTextId != 0) {
            binding.callStatusLabel.text = getString(statusTextId)
        }

        if (!isCallEnded) {
            updateHoldButton(state == Call.STATE_HOLDING)
        }
        updateTwoCallActions(call, isActive = !isCallEnded && state == Call.STATE_ACTIVE)
    }

    private fun updateTwoCallActions(call: Call, isActive: Boolean) {
        canManageConference = !isCallEnded && call.hasCapability(Call.Details.CAPABILITY_MANAGE_CONFERENCE)
        setActionButtonEnabled(binding.callSwap, isActive)
        setActionButtonEnabled(binding.callMerge, isActive)
    }

    private fun updateState() {
        val phoneState = CallManager.getPhoneState()
        if (phoneState is SingleCall) {
            updateCallState(phoneState.call)
            updateCallOnHoldState(null)
            val state = phoneState.call.getStateCompat()
            val isSingleCallActionsEnabled = !isCallEnded && (state == Call.STATE_ACTIVE || state == Call.STATE_DISCONNECTED
                || state == Call.STATE_DISCONNECTING || state == Call.STATE_HOLDING)
            setActionButtonEnabled(binding.callToggleHold, isSingleCallActionsEnabled)
            canAddCall = isSingleCallActionsEnabled
        } else if (phoneState is TwoCalls) {
            updateCallState(phoneState.active)
            updateCallOnHoldState(phoneState.onHold)
            canAddCall = false
        }

        // with two calls there is nothing behind More unless one of them is a conference
        binding.callMore.beVisibleIf(phoneState is SingleCall || canManageConference)
        setActionButtonEnabled(binding.callMore, canAddCall || canManageConference)
        updateCallAudioState(CallManager.getCallAudioRoute())
    }

    private fun updateCallOnHoldState(call: Call?) {
        val hasCallOnHold = call != null
        if (hasCallOnHold) {
            getCallContact(applicationContext, call) { contact ->
                runOnUiThread {
                    binding.onHoldCallerName.text = getContactNameOrNumber(contact)
                }
            }
        }
        binding.apply {
            onHoldStatusHolder.beVisibleIf(hasCallOnHold)
            callToggleHold.beVisibleIf(!hasCallOnHold)
            callSwap.beVisibleIf(hasCallOnHold)
            callMerge.beVisibleIf(hasCallOnHold)
        }
    }

    private fun updateCallContactInfo(call: Call?) {
        getCallContact(applicationContext, call) { contact ->
            if (call != CallManager.getPrimaryCall()) {
                return@getCallContact
            }
            callContact = contact
            val avatar = if (!call.isConference()) contact.photoUri else null
            runOnUiThread {
                updateOtherPersonsInfo(avatar)
                checkCalledSIMCard()
            }
        }
    }

    private fun acceptCall() {
        CallManager.accept()
    }

    private fun setupSilenceButton() = binding.apply {
        callSilenceRinger.setOnClickListener {
            silenceRinger()
        }
    }

    /** Message silences first, then offers the replies. */
    private fun setupDeclineMessageButton() = binding.apply {
        callDeclineMessage.setOnClickListener {
            openDeclinePicker()
        }
    }

    private fun takeDeclinePickerRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(OPEN_DECLINE_PICKER, false) == true) {
            intent.removeExtra(OPEN_DECLINE_PICKER)
            openDeclineOnRinging = true
        }
    }

    /**
     * The Message button (and the notification's Message action). Silences the ringing at once, then
     * offers the caller's own replies, the general ones, and a box for a new one. Cancelling leaves
     * the call ringing — silently — so Decline and Accept still work.
     */
    private fun openDeclinePicker() {
        if (declineDialog?.isShowing == true || CallManager.getState() != Call.STATE_RINGING) {
            return
        }

        if (CallManager.getPrimaryCall().getRawNumber().isEmpty()) {
            return
        }

        silenceRinger()
        if (hasPermission(PERMISSION_SEND_SMS)) {
            showDeclinePicker()
        } else {
            // without the permission Telecom's own respond-via-SMS still sends it, so the picker
            // opens either way
            handlePermission(PERMISSION_SEND_SMS) { showDeclinePicker() }
        }
    }

    /** Whether the picker may (still) open: a live, ringing call from a number, and no picker up yet. */
    private fun canOfferDeclinePicker(call: Call): Boolean {
        val isOpen = isFinishing || isDestroyed || declineDialog?.isShowing == true
        return !isOpen && call.getRawNumber().isNotEmpty() && call.getStateCompat() == Call.STATE_RINGING
    }

    private fun showDeclinePicker() {
        val call = CallManager.getPrimaryCall() ?: return
        if (!canOfferDeclinePicker(call)) {
            return
        }

        val number = call.getRawNumber()
        val name = callContact?.name?.takeIf { it.isNotEmpty() } ?: number
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val rows = declinePickerRows(number, name)
            addView(DeclineMessageViews.cappedScroll(this@CallActivity, rows, DECLINE_PICKER_MAX_HEIGHT))
            addView(declinePickerCompose(number, name))
        }

        val builder = getAlertDialogBuilder().setNegativeButton(R.string.cancel, null)
        setupDialogStuff(content, builder, titleText = "${getString(R.string.sk_decline_title)} — $name") { dialog ->
            declineDialog = dialog
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            dialog.setOnDismissListener {
                if (declineDialog === dialog) {
                    declineDialog = null
                }
            }
        }
    }

    /** The caller's own replies under "For <name>", then the general ones. */
    private fun declinePickerRows(number: String, name: String): View {
        val (own, general) = DeclineMessagesPrefs.listFor(this, number)
        if (own.isNotEmpty() && name != number) {
            DeclineMessagesPrefs.setCallerName(this, number, name)
        }

        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun row(text: String) = rows.addView(DeclineMessageViews.rowView(this, text) {
            sendDeclineMessage(number, name, text, typed = false)
        })

        if (own.isNotEmpty()) {
            rows.addView(DeclineMessageViews.headerView(this, getString(R.string.sk_decline_for_caller, name)))
            own.forEach { row(it) }
            if (general.isNotEmpty()) {
                rows.addView(DeclineMessageViews.headerView(this, getString(R.string.sk_decline_general)))
            }
        }
        general.forEach { row(it) }
        return rows
    }

    /** The box for a new message, with its send button. */
    private fun declinePickerCompose(number: String, name: String): View {
        val input = DeclineMessageViews.messageInput(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val send = ImageView(this).apply {
            setImageResource(R.drawable.ic_send_vector)
            applyColorFilter(themeColor(ThemeSlot.CALL_SEND))
            contentDescription = getString(R.string.sk_decline_send)
            setPadding(resources.getDimensionPixelSize(R.dimen.decline_send_padding))
            setOnClickListener {
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    sendDeclineMessage(number, name, text, typed = true)
                }
            }
        }

        val pad = resources.getDimensionPixelSize(R.dimen.decline_compose_padding)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(resources.getDimensionPixelSize(R.dimen.decline_compose_padding_start), pad, pad, pad / 2)
            addView(input)
            addView(send)
        }
    }

    /**
     * Declines the call and sends [text] from the SIM the call came in on — ourselves through that
     * SIM's SmsManager when we hold SEND_SMS, otherwise through Telecom's respond-via-SMS, which
     * knows the call's account too. A newly typed message is then offered for keeping, with the
     * screen held until that is answered.
     */
    private fun sendDeclineMessage(number: String, name: String, text: String, typed: Boolean) {
        declineDialog?.let {
            declineDialog = null
            it.dismiss()
        }

        val call = CallManager.getPrimaryCall()
        if (call == null || call.getStateCompat() != Call.STATE_RINGING) {
            return
        }

        val (own, general) = DeclineMessagesPrefs.listFor(this, number)
        val isNew = typed && text !in own && text !in general
        isSavingDeclineMessage = isNew
        binding.incomingCallHolder.beInvisible() // the text above keeps its place

        val handle = runCatching { call.details?.accountHandle }.getOrNull()
        val canSendOurselves = hasPermission(PERMISSION_SEND_SMS) &&
            DeclineSms.subscriptionIdFor(this, handle) != android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID
        val canTelecomSend = call.details?.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT) == true

        when {
            canSendOurselves -> {
                endCall()
                val sent = DeclineSms.send(this, handle, number, text)
                toast(if (sent) R.string.sk_decline_sent else R.string.sk_decline_not_sent)
            }

            canTelecomSend -> {
                call.reject(true, text)
                endCall(reject = false)
                toast(R.string.sk_decline_sent_by_system)
            }

            else -> {
                endCall()
                toast(R.string.sk_decline_not_sent)
            }
        }

        if (isNew) {
            askToSaveDeclineMessage(number, name, text)
        }
    }

    private fun askToSaveDeclineMessage(number: String, name: String, text: String) {
        val choices = listOf<Pair<String, () -> Unit>>(
            getString(R.string.sk_decline_save_everyone) to { DeclineMessagesPrefs.addGlobal(this, text) },
            getString(R.string.sk_decline_save_caller, name) to {
                if (name != number) {
                    DeclineMessagesPrefs.setCallerName(this, number, name)
                }
                DeclineMessagesPrefs.addForNumber(this, number, text)
            },
            getString(R.string.sk_decline_save_no) to {}
        )

        var dialog: AlertDialog? = null
        val view = DeclineMessageViews.rowsView(this, choices.map { it.first }, DECLINE_PICKER_MAX_HEIGHT) { which ->
            choices[which].second()
            dialog?.dismiss()
        }

        setupDialogStuff(view, getAlertDialogBuilder(), titleText = getString(R.string.sk_decline_save_title)) {
            dialog = it
            it.setOnDismissListener {
                isSavingDeclineMessage = false
                safeFinishAndRemoveTask()
            }
        }

        // the activity may already be finishing on some path; never leave the screen stuck
        if (dialog == null) {
            isSavingDeclineMessage = false
            safeFinishAndRemoveTask()
        }
    }

    private fun setupBlockButton() = binding.apply {
        callBlock.setOnClickListener {
            blockCaller()
        }
    }

    private fun setupBlockUndoBar() = binding.apply {
        blockUndoAction.setOnClickListener {
            undoBlock()
        }

        // the fork's toast idiom: its own ground inside its own frame, built here from their roles
        blockUndoBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = resources.getDimension(R.dimen.block_undo_corner_radius)
            setColor(themeColor(ThemeSlot.CALL_UNDO_GROUND))
            val stroke = resources.getDimensionPixelSize(R.dimen.block_undo_stroke_width)
            setStroke(stroke, themeColor(ThemeSlot.CALL_UNDO_FRAME))
        }

        blockUndoLabel.setTextColor(themeColor(ThemeSlot.CALL_UNDO_TEXT))
        blockUndoAction.asPill() // an action, so a pill — never a bare word
    }

    /**
     * Hang up and block in one tap. The block is written straight away rather than held for the
     * undo window: if the screen is torn down early the caller stays blocked, which is what the
     * tap asked for, and UNDO simply deletes the entry again. The call itself cannot be un-rejected.
     */
    private fun blockCaller() {
        val number = CallManager.getPrimaryCall().getRawNumber()
        if (number.isEmpty()) {
            return
        }

        // claim the finish before rejecting — otherwise the DISCONNECTED callback tears the screen
        // down long before the undo bar can be seen
        isBlockingCaller = true
        binding.callBlock.isEnabled = false
        binding.incomingCallHolder.beInvisible() // the text above keeps its place
        endCall()

        ensureBackgroundThread {
            val blocked = addBlockedNumber(number)
            runOnUiThread {
                if (blocked) {
                    showBlockUndoBar(number)
                } else {
                    // addBlockedNumber has already reported the failure; there is nothing to undo
                    isBlockingCaller = false
                    safeFinishAndRemoveTask()
                }
            }
        }
    }

    private fun showBlockUndoBar(number: String) {
        blockedNumber = number
        binding.blockUndoLabel.text = getString(R.string.number_blocked)
        binding.blockUndoAction.isEnabled = true
        binding.blockUndoBar.beVisible()

        blockUndoHandler.removeCallbacksAndMessages(null)
        blockUndoHandler.postDelayed(BLOCK_UNDO_TIMEOUT_MS) {
            dismissBlockUndoBar()
        }
    }

    private fun undoBlock() {
        val number = blockedNumber ?: return
        blockUndoHandler.removeCallbacksAndMessages(null)
        binding.blockUndoAction.isEnabled = false

        ensureBackgroundThread {
            deleteBlockedNumber(number)
            runOnUiThread {
                toast(R.string.number_unblocked)
                dismissBlockUndoBar()
            }
        }
    }

    private fun dismissBlockUndoBar() {
        blockUndoHandler.removeCallbacksAndMessages(null)
        blockedNumber = null
        binding.blockUndoBar.beGone()
        isBlockingCaller = false
        safeFinishAndRemoveTask()
    }

    private fun silenceRinger() {
        if (CallManager.isRingerSilenced() || CallManager.getState() != Call.STATE_RINGING) {
            return
        }

        if (!CallManager.silenceRinger()) {
            toast(R.string.unknown_error_occurred)
        }
    }

    private fun updateRingerSilencedState() {
        val silenced = CallManager.isRingerSilenced()
        binding.callSilenceRinger.apply {
            isEnabled = !silenced
            contentDescription = getString(if (silenced) R.string.ringer_silenced else R.string.silence_ringer)
            setLabel(if (silenced) R.string.silenced else R.string.silence)
        }
        if (silenced) {
            toggleButtonColor(binding.callSilenceRinger, true)
        } else {
            val color = themeColor(ThemeSlot.CALL_SILENCE)
            binding.callSilenceRinger.setOutlined(color, color)
        }
    }

    private fun isVolumeKey(keyCode: Int) = keyCode == KeyEvent.KEYCODE_VOLUME_UP
        || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    /**
     * Either volume key silences a ringing call instead of changing the volume. Most ROMs never let
     * the key get this far — the window manager either silences the ringer itself (AOSP) or keeps
     * the key for its own volume panel (EMUI), which is why CallService also watches the ring volume
     * for a change. This covers the ROMs that do deliver the key. Once silenced, the keys control
     * the volume again.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isRinging = CallManager.getState() == Call.STATE_RINGING && !CallManager.isRingerSilenced()
        if (isVolumeKey(event.keyCode) && isRinging) {
            consumedVolumeKeyDownTime = event.downTime
            if (event.action == KeyEvent.ACTION_DOWN) {
                silenceRinger()
            }
            return true
        }

        // swallow the release of a press we already turned into "silence the ringer", otherwise the
        // volume panel still pops up on the release alone
        if (isVolumeKey(event.keyCode) && event.downTime == consumedVolumeKeyDownTime) {
            if (event.action == KeyEvent.ACTION_UP) {
                consumedVolumeKeyDownTime = 0L
            }
            return true
        }

        return super.dispatchKeyEvent(event)
    }

    private fun initOutgoingCallUI() {
        enableProximitySensor()
        binding.incomingCallHolder.beGone()
        binding.ongoingCallHolder.beVisible()
    }

    private fun callRinging() {
        if (!isCallEnded) {
            binding.incomingCallHolder.beVisible()
        }
        updateRingerSilencedState()

        // opened from the notification's Message action — go straight to the picker
        if (openDeclineOnRinging) {
            openDeclineOnRinging = false
            binding.root.post { openDeclinePicker() }
        }
    }

    private fun callStarted() {
        declineDialog?.dismiss()   // answered (here or elsewhere) — nothing to decline
        enableProximitySensor()
        binding.incomingCallHolder.beGone()
        binding.ongoingCallHolder.beVisible()
        callDurationHandler.removeCallbacks(updateCallDurationTask)
        callDurationHandler.post(updateCallDurationTask)
    }

    private fun showPhoneAccountPicker() {
        if (callContact != null) {
            getHandleToUse(intent, callContact!!.number) { handle ->
                CallManager.getPrimaryCall()?.phoneAccountSelected(handle, false)
            }
        }
    }

    private fun endCall(reject: Boolean = true) {
        if (reject) {
            CallManager.reject()
        }
        declineDialog?.dismiss()
        disableProximitySensor()
        audioRouteChooserDialog?.dismissAllowingStateLoss()

        if (isCallEnded) {
            safeFinishAndRemoveTask()
            return
        }

        try {
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (ignored: Exception) {
        }

        isCallEnded = true
        runOnUiThread {
            if (callDuration > 0) {
                disableAllActionButtons()
                @SuppressLint("SetTextI18n")
                binding.callStatusLabel.text = "${callDuration.getFormattedDuration()} (${getString(R.string.call_ended)})"
                Handler(mainLooper).postDelayed(3000) {
                    safeFinishAndRemoveTask()
                }
            } else {
                disableAllActionButtons()
                binding.callStatusLabel.text = getString(R.string.call_ended)
                if (!isBlockingCaller && !isSavingDeclineMessage) {
                    finish()
                }
            }
        }
    }

    private fun safeFinishAndRemoveTask() {
        // while the undo bar (or the "save this message?" prompt) is up it owns the finish, so the
        // screen outlives the rejected call
        if (isBlockingCaller || isSavingDeclineMessage) {
            return
        }

        try {
            if (intent != null) {
                finishAndRemoveTask()
            } else {
                finish()
            }
        } catch (_: Exception) {
            finish()
        }
    }

    private val callCallback = object : CallManagerListener {
        override fun onStateChanged() {
            updateState()
        }

        override fun onAudioStateChanged(audioState: AudioRoute) {
            updateCallAudioState(audioState)
        }

        override fun onPrimaryCallChanged(call: Call) {
            callDurationHandler.removeCallbacks(updateCallDurationTask)
            updateCallContactInfo(call)
            updateState()
        }

        override fun onRingerSilenced() {
            runOnUiThread {
                updateRingerSilencedState()
            }
        }
    }

    private val updateCallDurationTask = object : Runnable {
        override fun run() {
            callDuration = CallManager.getPrimaryCall().getCallDuration()
            if (!isCallEnded) {
                binding.callStatusLabel.text = callDuration.getFormattedDuration()
                callDurationHandler.postDelayed(this, 1000)
            }
        }
    }

    // Shown OVER the lock screen, never asking to dismiss it: a call is answered, declined and run from
    // here without unlocking. Upstream also called requestDismissKeyguard, which on a secure lock puts
    // the password bouncer up — and since folding the Mate XT resizes the screen and recreates this
    // activity, folding a ringing phone replaced the call screen with a password prompt while the
    // caller waited. Anything launched from here that really needs the phone unlocked (a contact, an
    // app) gets the system's own unlock prompt at that moment.
    @SuppressLint("NewApi")
    private fun addLockScreenFlags() {
        if (isOreoMr1Plus()) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            screenOnWakeLock = powerManager.newWakeLock(PowerManager.FULL_WAKE_LOCK, "org.fossify.phone:full_wake_lock")
            screenOnWakeLock!!.acquire(5 * 1000L)
        } catch (e: Exception) {
        }
    }

    private fun enableProximitySensor() {
        if (!config.disableProximitySensor && (proximityWakeLock == null || proximityWakeLock?.isHeld == false)) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            proximityWakeLock = powerManager.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "org.fossify.phone:wake_lock")
            proximityWakeLock!!.acquire(60 * MINUTE_SECONDS * 1000L)
        }
    }

    private fun disableProximitySensor() {
        if (proximityWakeLock?.isHeld == true) {
            proximityWakeLock!!.release()
        }
    }

    private fun disableAllActionButtons() {
        (controlButtons() + binding.callEnd).forEach { setActionButtonEnabled(it, enabled = false) }
    }

    private fun setActionButtonEnabled(button: View, enabled: Boolean) {
        button.apply {
            isEnabled = enabled
            alpha = if (enabled) 1.0f else LOWER_ALPHA
        }
    }

    /**
     * The call screen's own roles, over what `updateTextColors` painted as plain text: the buttons with
     * their sizes and labels, the lines about the call, the held call's bar, and the in-call dialpad's
     * typed number, digits and letters. No colour is in the layout.
     */
    private fun applyCallScreenRoles() = binding.apply {
        val label = themeColor(ThemeSlot.CALL_BUTTON_LABEL)
        val handset = themeColor(ThemeSlot.CALL_HANDSET)
        callAccept.setFilled(themeColor(ThemeSlot.CALL_ACCEPT_RING), handset, label)
        callDecline.setFilled(themeColor(ThemeSlot.CALL_END_RING), handset, label)
        callEnd.setFilled(themeColor(ThemeSlot.CALL_END_RING), handset, label)
        listOf(callAccept, callDecline, callEnd)
            .forEach { it.setButtonSize(themeDimenDp(ThemeDimen.CALL_DECISION_SIZE)) }

        fun small(button: CallButtonView, slot: ThemeSlot, labelSlot: ThemeSlot = slot) {
            button.setOutlined(themeColor(slot), themeColor(labelSlot))
            button.setButtonSize(themeDimenDp(ThemeDimen.CALL_SMALL_SIZE))
        }
        small(callSilenceRinger, ThemeSlot.CALL_SILENCE)
        small(callDeclineMessage, ThemeSlot.CALL_MESSAGE)
        small(callAcceptSpeaker, ThemeSlot.CALL_ACCEPT_SPEAKER)
        small(callBlock, ThemeSlot.CALL_BLOCK, ThemeSlot.CALL_BLOCK_LABEL)

        controlButtons().forEach {
            toggleButtonColor(it, false)
            it.setButtonSize(themeDimenDp(ThemeDimen.CALL_CONTROL_SIZE))
        }

        callOriginIcon.setImageDrawable(ownLauncherIcon())
        applyTextRole(callOriginName, ThemeSlot.CALL_ORIGIN)
        applyTextRole(callSimName, ThemeSlot.CALL_SIM_NAME)
        applyTextRole(callPlaceName, ThemeSlot.CALL_PLACE)
        applyTextRole(callStatusLabel, ThemeSlot.CALL_STATUS)
        applyTextRole(holdStatusLabel, ThemeSlot.CALL_STATUS)
        holdStatusLabel.setTextColor(themeColor(ThemeSlot.CALL_ON_HOLD))

        onHoldStatusHolder.setBackgroundColor(themeColor(ThemeSlot.CALL_HELD_GROUND))
        val held = themeColor(ThemeSlot.CALL_HELD_TEXT)
        onHoldCallerName.setTextColor(held)
        onHoldLabel.setTextColor(held)
        imageView.applyColorFilter(held)

        dialpadInput.setTextColor(themeColor(ThemeSlot.DIALPAD_INPUT))
        (dialpadInclude.root as? ViewGroup)?.applyDialpadKeyTextRoles()
    }

    private fun applyTextRole(view: TextView, slot: ThemeSlot) {
        view.setTextColor(themeColor(slot))
        view.applyThemeFont(slot)
    }

    // The handle while it is dragged toward a side: the handset of that side, in its arrow's colour
    private fun dragHandleGlyph(accepting: Boolean) = resources.getColoredDrawableWithColor(
        if (accepting) R.drawable.ic_phone_vector else R.drawable.ic_phone_down_vector,
        themeColor(if (accepting) ThemeSlot.CALL_ACCEPT else ThemeSlot.CALL_DECLINE),
    )

    /** On: filled in the accent, the icon in the ground's colour. Off: outlined. */
    private fun toggleButtonColor(view: CallButtonView, enabled: Boolean) {
        val label = themeColor(ThemeSlot.CALL_BUTTON_LABEL)
        if (enabled) {
            view.setFilled(themeColor(ThemeSlot.CALL_CONTROL_ACTIVE), themeColor(ThemeSlot.CALL_ON_ICON), label)
        } else {
            view.setOutlined(themeColor(ThemeSlot.CALL_CONTROL_INACTIVE), label)
        }
    }

    private fun clearChar(view: View) {
        binding.dialpadInput.dispatchKeyEvent(binding.dialpadInput.getKeyEvent(KeyEvent.KEYCODE_DEL))
    }

    private fun clearInput(): Boolean {
        binding.dialpadInput.setText("");
        return true;
    }
}
