package app.budgetsync.assistant

import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import app.budgetsync.TestDb
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Only an app signed with the same key may use the provider. */
@RunWith(RobolectricTestRunner::class)
class AssistantProviderTest {
    private val permission = "app.budgetsync.permission.ASSISTANT"

    @After fun close() = TestDb.forget()

    @Test fun aCallerWithoutThePermissionIsRefused() {
        val db = TestDb.open()
        val uri = Uri.parse("content://app.budgetsync.assistant")
        assertThrows(SecurityException::class.java) { TestDb.context.contentResolver.call(uri, "addExpense", null, null) }
        assertTrue(runBlocking { db.expenseDao().allNow() }.isEmpty())
    }

    @Test fun thePermissionIsOnlyGivenToAppsWithTheSameSignature() {
        val pm = TestDb.context.packageManager
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, pm.getPermissionInfo(permission, 0).protection)
        val providers = pm.getPackageInfo(TestDb.context.packageName, PackageManager.GET_PROVIDERS).providers!!
        assertEquals(listOf(permission), providers.filter { it.exported }.map { it.readPermission })
        assertEquals(listOf(permission), providers.filter { it.exported }.map { it.writePermission })
    }
}
