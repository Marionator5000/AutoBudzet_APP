package pl.autobudzet.app.daily

import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.ui.OfflineApp
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = OfflineApp::class)
class DailyWorkerTest {
    private val app = ApplicationProvider.getApplicationContext<OfflineApp>()

    private fun waiting() = WorkManager.getInstance(app).getWorkInfosForUniqueWork("codziennie").get().filter { it.state == WorkInfo.State.ENQUEUED }

    @Test fun `po sprawdzeniu umawia następny dzień, a ponowny start aplikacji niczego nie dubluje`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        DailyWorker.schedule(app)
        DailyWorker.schedule(app)
        val first = waiting().single()
        assertTrue(first.initialDelayMillis in 1..TimeUnit.HOURS.toMillis(24))

        WorkManagerTestInitHelper.getTestDriver(app)!!.setInitialDelayMet(first.id)
        val until = System.currentTimeMillis() + 5_000
        while (waiting().none { it.id != first.id } && System.currentTimeMillis() < until) Thread.sleep(20)
        val next = waiting().single()
        assertNotEquals(first.id, next.id)
        assertEquals(WorkInfo.State.SUCCEEDED, WorkManager.getInstance(app).getWorkInfoById(first.id).get()!!.state)
        assertTrue(next.initialDelayMillis in 1..TimeUnit.HOURS.toMillis(24))
    }
}
