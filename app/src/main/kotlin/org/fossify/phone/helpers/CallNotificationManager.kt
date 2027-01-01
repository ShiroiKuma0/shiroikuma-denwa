package org.fossify.phone.helpers

import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.widget.RemoteViews
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.extensions.setText
import org.fossify.commons.extensions.setVisibleIf
import org.fossify.phone.R
import org.fossify.phone.activities.CallActivity
import org.fossify.phone.extensions.getRawNumber
import org.fossify.phone.extensions.numberOrigin
import org.fossify.phone.extensions.ownLauncherIconRes
import org.fossify.phone.models.CallContact
import org.fossify.phone.receivers.CallActionReceiver

class CallNotificationManager(private val context: Context) {
    companion object {
        private const val CALL_NOTIFICATION_ID = 42
        private const val ACCEPT_CALL_CODE = 0
        private const val DECLINE_CALL_CODE = 1
        private const val DECLINE_MESSAGE_CODE = 2

        // the SMS glyph is drawn white; a mid grey reads on both light and dark notification shades
    }

    private val notificationManager = context.notificationManager
    private val callContactAvatarHelper = CallContactAvatarHelper(context)

    /**
     * [lowPriority]: on the quiet channel, without a banner — for a call whose screen we raise ourselves.
     * Without [raisesScreen] the banner is all there is, on a locked phone too — an unknown foreign caller.
     */
    @SuppressLint("NewApi")
    fun setupNotification(lowPriority: Boolean = false, raisesScreen: Boolean = true) {
        getCallContact(context.applicationContext, CallManager.getPrimaryCall()) { callContact ->
            val callContactAvatar = callContactAvatarHelper.getCallContactAvatar(callContact)
            val callState = CallManager.getState()
            val isHighPriority = callState == Call.STATE_RINGING && !lowPriority
            val channelId =
                if (isHighPriority) "simple_dialer_call_high_priority" else "simple_dialer_call"
            createNotificationChannel(isHighPriority, channelId)

            val openAppIntent = CallActivity.getStartIntent(context)
            val openAppPendingIntent =
                PendingIntent.getActivity(context, 0, openAppIntent, PendingIntent.FLAG_MUTABLE)

            val acceptCallIntent = Intent(context, CallActionReceiver::class.java)
            acceptCallIntent.action = ACCEPT_CALL
            val acceptPendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    ACCEPT_CALL_CODE,
                    acceptCallIntent,
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
                )

            val declineCallIntent = Intent(context, CallActionReceiver::class.java)
            declineCallIntent.action = DECLINE_CALL
            val declinePendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    DECLINE_CALL_CODE,
                    declineCallIntent,
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
                )

            var callerName = callContact.name.ifEmpty { context.getString(R.string.unknown_caller) }
            if (callContact.numberLabel.isNotEmpty()) {
                callerName += " - ${callContact.numberLabel}"
            }

            val contentTextId = when (callState) {
                Call.STATE_RINGING -> R.string.is_calling
                Call.STATE_DIALING -> R.string.dialing
                Call.STATE_DISCONNECTED -> R.string.call_ended
                Call.STATE_DISCONNECTING -> R.string.call_ending
                else -> R.string.ongoing_call
            }

            val collapsedView = RemoteViews(context.packageName, R.layout.call_notification).apply {
                setText(R.id.notification_caller_name, callerName)
                showOrigin(callContact, context.getString(contentTextId))
                // which app the call is in, as on the call screen
                setImageViewResource(R.id.notification_origin_icon, context.ownLauncherIconRes())
                setVisibleIf(R.id.notification_accept_call, callState == Call.STATE_RINGING)
                setupDeclineMessageAction(callState)

                // the three buttons are masks in the layout, coloured here from their roles
                val decline = context.themeColor(ThemeSlot.NOTIFICATION_DECLINE)
                val accept = context.themeColor(ThemeSlot.NOTIFICATION_ACCEPT)
                setInt(R.id.notification_decline_call, "setColorFilter", decline)
                setInt(R.id.notification_accept_call, "setColorFilter", accept)
                setOnClickPendingIntent(R.id.notification_decline_call, declinePendingIntent)
                setOnClickPendingIntent(R.id.notification_accept_call, acceptPendingIntent)

                if (callContactAvatar != null) {
                    setImageViewBitmap(
                        R.id.notification_thumbnail,
                        callContactAvatarHelper.getCircularBitmap(callContactAvatar)
                    )
                } else if (callContact.name.isEmpty() || callContact.name == callContact.number) {
                    // hidden caller, or a visible number not saved as a contact — show the icon as-is
                    setImageViewResource(R.id.notification_thumbnail, R.drawable.ic_unknown_contact)
                }
            }

            val builder = Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_phone_vector)
                .setContentIntent(openAppPendingIntent)
                .setCategory(Notification.CATEGORY_CALL)
                .setCustomContentView(collapsedView)
                .setOngoing(true)
                .setUsesChronometer(callState == Call.STATE_ACTIVE)
                .setChannelId(channelId)
                .setStyle(Notification.DecoratedCustomViewStyle())

            if (isHighPriority && raisesScreen) {
                builder.setFullScreenIntent(openAppPendingIntent, true)
            }

            val notification = builder.build()
            // it's rare but possible for the call state to change by now
            if (CallManager.getState() == callState) {
                notificationManager.notify(CALL_NOTIFICATION_ID, notification)
            }
        }
    }

    // Where the caller's number is from: the flag before it, the spam mark after it, the country and the
    // network before what the call is doing — on the lines there are, since a banner has room for no more.
    private fun RemoteViews.showOrigin(contact: CallContact, status: String) {
        val number = CallManager.getPrimaryCall().getRawNumber()
        val isContact = contact.name.isNotEmpty() && contact.name != contact.number
        val origin = context.numberOrigin(number, isContact)
        val line = listOf(origin.place, status).filter { it.isNotEmpty() }.joinToString(" · ")
        setText(R.id.notification_call_status, line)
        setVisibleIf(R.id.notification_flag, origin.flag != 0)
        if (origin.flag != 0) {
            setImageViewResource(R.id.notification_flag, origin.flag)
        }

        setVisibleIf(R.id.notification_spam, origin.spam.isNotEmpty())
        setText(R.id.notification_spam_text, origin.spam)
        setTextColor(R.id.notification_spam_text, context.themeColor(ThemeSlot.SPAM_TEXT))
        setInt(R.id.notification_spam_ground, "setColorFilter", context.themeColor(ThemeSlot.SPAM_GROUND))
    }

    /**
     * Message: opens the call screen on the decline-message picker. The replies cannot be listed inside
     * a notification, so this is an activity, not a RemoteInput (as in shiroikuma-jami). Only for a
     * ringing call from a number — a withheld caller cannot be texted.
     */
    private fun RemoteViews.setupDeclineMessageAction(callState: Int?) {
        val pendingIntent = PendingIntent.getActivity(
            context,
            DECLINE_MESSAGE_CODE,
            CallActivity.getDeclineMessageIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canDecline = callState == Call.STATE_RINGING && CallManager.getPrimaryCall().getRawNumber().isNotEmpty()
        setVisibleIf(R.id.notification_decline_message, canDecline)
        setInt(R.id.notification_decline_message, "setColorFilter", context.themeColor(ThemeSlot.NOTIFICATION_MESSAGE))
        setOnClickPendingIntent(R.id.notification_decline_message, pendingIntent)
    }

    fun createNotificationChannel(isHighPriority: Boolean, channelId: String) {
        val name = if (isHighPriority) {
            context.getString(R.string.call_notification_channel_high_priority)
        } else {
            context.getString(R.string.call_notification_channel)
        }

        val importance = if (isHighPriority) IMPORTANCE_HIGH else IMPORTANCE_DEFAULT
        NotificationChannel(channelId, name, importance).apply {
            setSound(null, null)
            notificationManager.createNotificationChannel(this)
        }
    }

    fun cancelNotification() {
        notificationManager.cancel(CALL_NOTIFICATION_ID)
    }
}
