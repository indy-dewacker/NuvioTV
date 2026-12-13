package com.nuvio.tv.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.nuvio.tv.domain.model.AppIconOption
import io.mockk.EqMatcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppIconManagerTest {
    private val pkg = "com.test.app"
    private val prefix = "com.nuvio.tv.launcher."
    private val aliases = listOf(
        "AppIconDefault", "AppIconArcticBlue", "AppIconEmerald",
        "AppIconRoseGold", "AppIconCopper", "AppIconGraphite", "AppIconViolet"
    )
    private val states = mutableMapOf<String, Int>()
    private lateinit var context: Context

    @Before
    fun setUp() {
        mockkConstructor(ComponentName::class)
        aliases.forEach { alias ->
            val className = prefix + alias
            every {
                constructedWith<ComponentName>(EqMatcher(pkg), EqMatcher(className)).className
            } returns className
        }
        val packageManager = mockk<PackageManager>(relaxed = true)
        every { packageManager.getComponentEnabledSetting(any()) } answers {
            states[firstArg<ComponentName>().className] ?: PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        }
        every { packageManager.setComponentEnabledSetting(any(), any(), any()) } answers {
            states[firstArg<ComponentName>().className] = secondArg()
        }
        context = mockk {
            every { this@mockk.packageName } returns pkg
            every { this@mockk.packageManager } returns packageManager
        }
    }

    @After
    fun tearDown() {
        unmockkConstructor(ComponentName::class)
    }

    private fun state(alias: String) = states[prefix + alias]

    @Test
    fun `fresh install with no explicit alias state reports violet`() {
        val manager = AppIconManager(context)

        assertEquals(AppIconOption.VIOLET, manager.state.value.selected)
    }

    @Test
    fun `no enabled alias and a disabled violet alias restores violet`() {
        states[prefix + "AppIconViolet"] = PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        val manager = AppIconManager(context)

        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state("AppIconViolet"))
        assertEquals(AppIconOption.VIOLET, manager.state.value.selected)
    }

    @Test
    fun `selecting original switches to it and selecting violet switches back`() {
        val manager = AppIconManager(context)

        assertTrue(manager.select(AppIconOption.ORIGINAL))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state("AppIconDefault"))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state("AppIconViolet"))
        assertEquals(AppIconOption.ORIGINAL, manager.state.value.selected)

        assertTrue(manager.select(AppIconOption.VIOLET))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state("AppIconViolet"))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state("AppIconDefault"))
        assertEquals(AppIconOption.VIOLET, manager.state.value.selected)
    }

    @Test
    fun `an explicitly enabled original alias is reported as original`() {
        states[prefix + "AppIconDefault"] = PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        assertEquals(AppIconOption.ORIGINAL, AppIconManager(context).state.value.selected)
    }
}
