package pl.autobudzet.app.daily

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pl.autobudzet.app.MainActivity
import pl.autobudzet.app.R

class Notifications(private val context: Context) {
    /** False, gdy użytkownik wyłączył powiadomienia. */
    @SuppressLint("MissingPermission") // areNotificationsEnabled obejmuje też zgodę z Androida 13
    fun show(notice: Notice): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Terminy i raty").build(),
        )
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManagerCompat.IMPORTANCE_NONE) return false
        val intent = Intent(context, MainActivity::class.java).putExtra(OPEN, notice.open)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val code = "${notice.tag}/${notice.id}".hashCode()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_powiadomienie).setColor(0xFFD01F3C.toInt())
            .setContentTitle(notice.title).setContentText(notice.text).setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
            .setContentIntent(PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build()
        manager.notify(notice.tag, notice.id, notification)
        return true
    }

    /** Zdejmuje powiadomienie o terminie, który już załatwiono. */
    fun hideReminder(id: Long) = NotificationManagerCompat.from(context).cancel(REMINDER_TAG, id.toInt())

    /** Wpis raty jest już otwarty, więc pytanie o przebieg nie jest potrzebne. */
    fun hideInstallment(id: Long) = NotificationManagerCompat.from(context).cancel(INSTALLMENT_TAG, id.toInt())

    companion object {
        const val INSTALLMENT_TAG = "rata"
        const val REMINDER_TAG = "termin"
        const val OPEN = "otworz"
        /** Za przedrostkiem stoi numer auta. */
        const val REMINDERS = "terminy/"

        /** Za przedrostkiem stoi numer wpisu. */
        const val ENTRY = "wpis/"
        private const val CHANNEL = "terminy"
    }
}
