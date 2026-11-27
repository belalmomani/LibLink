package com.liblink.app

import android.app.Application
import com.liblink.app.data.ProjectRepository
import com.liblink.app.storage.Trash
import com.liblink.app.work.Notifier
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK

class LibLinkApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannel(this)
        // حذف الملفات التي مضى عليها أكثر من 3 أيام في سلة المحذوفات
        Thread { runCatching { Trash.purge(this) } }.start()
        // تهيئة Start.io فقط عند وضع App ID حقيقي
        val id = getString(R.string.start_io_app_id)
        if (adsEnabled(id)) {
            // الإعلانات التجريبية تؤكد أن الربط يعمل قبل اعتماد التطبيق في Start.io
            val test = ProjectRepository(this).testAds()
            StartAppSDK.setTestAdsEnabled(test)
            StartAppSDK.init(this, id, false) // false = بدون إعلانات الإرجاع
            StartAppSDK.setTestAdsEnabled(test)
            StartAppAd.disableSplash()        // تعطيل شاشة البداية الإعلانية
            AdsConsent.apply(this)            // موافقة المستخدم على إعلانات مخصّصة (إن اختارها)
        }
    }

    companion object {
        fun adsEnabled(id: String) = id.isNotBlank() && id != "YOUR_STARTIO_APP_ID"
    }
}

// موافقة المستخدم على الإعلانات المخصّصة (Start.io يطلبها للمستخدمين في الاتحاد الأوروبي، ونطبّقها على الجميع). الافتراضي: لا موافقة
object AdsConsent {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("ads_consent", android.content.Context.MODE_PRIVATE)
    // -1 لم يُسأل بعد، 0 رفض، 1 وافق
    fun state(c: android.content.Context): Int = prefs(c).getInt("pas", -1)
    fun set(c: android.content.Context, granted: Boolean) {
        prefs(c).edit().putInt("pas", if (granted) 1 else 0).apply()
        apply(c)
    }
    fun apply(c: android.content.Context) {
        val s = state(c)
        if (s != -1) runCatching { StartAppSDK.setUserConsent(c, "pas", System.currentTimeMillis(), s == 1) }
    }
}
