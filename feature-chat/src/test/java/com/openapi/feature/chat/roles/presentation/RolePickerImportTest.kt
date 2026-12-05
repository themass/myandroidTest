package com.openapi.feature.chat.roles.presentation

import android.os.Looper
import com.openapi.feature.chat.presentation.FakeRolesRepository
import com.openapi.feature.chat.roles.data.RolesDependencies
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 导入角色卡的状态机：解析只预览、确认才建角色、失败给一句人话。
 *
 * 这里守的是「用户看到的东西和发出去的东西一致」：预览里的名字/简介/设定必须原样
 * 交给服务端，不能预览一套、发送另一套。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RolePickerImportTest {

    private lateinit var repo: FakeRolesRepository

    @Before
    fun setUp() {
        repo = FakeRolesRepository()
        RolesDependencies.install(repo)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `a valid card becomes a preview and is not written yet`() {
        val vm = RolePickerViewModel()
        idle()
        vm.onCardText("""{"name":"林澈","description":"冷静的图书管理员。","personality":"话少"}""")
        val state = vm.state.value
        assertEquals("林澈", state.importPreview?.name)
        assertNull(state.importError)
        assertEquals(0, repo.createdRoles.size)
    }

    @Test
    fun `confirm sends exactly what the preview showed`() {
        val vm = RolePickerViewModel()
        idle()
        vm.onCardText("""{"name":"林澈","description":"冷静","personality":"话少"}""")
        val preview = requireNotNull(vm.state.value.importPreview)

        vm.confirmImport()
        idle()

        assertEquals(1, repo.createdRoles.size)
        val (name, description, prompt) = repo.createdRoles.single()
        assertEquals(preview.name, name)
        assertEquals(preview.description, description)
        assertEquals(preview.prompt, prompt)
        // 自建角色没有分类，精选里看不到：确认导入后必须切到「全部」
        assertEquals(RoleFilter.All, vm.state.value.filter)
        assertEquals("林澈", vm.state.value.importedName)
        assertNull(vm.state.value.importPreview)
    }

    @Test
    fun `an unreadable card shows a reason instead of a preview`() {
        val vm = RolePickerViewModel()
        idle()
        vm.onCardText("not json")
        assertNull(vm.state.value.importPreview)
        assertNotNull(vm.state.value.importError)
        assertEquals(0, repo.createdRoles.size)
    }

    @Test
    fun `a read failure is surfaced`() {
        val vm = RolePickerViewModel()
        idle()
        vm.onCardReadFailed()
        assertNotNull(vm.state.value.importError)
    }
}
