package sondy.fasite.bluebridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sondy.fasite.bluebridge.engine.DisabledGenerationEngine
import sondy.fasite.bluebridge.engine.EngineBindings
import sondy.fasite.bluebridge.engine.EngineType

class AppVariantConfigTest {

    @Test
    fun openSourceRepoUrlsAreHttpsAndEnvIsOpenSource() {
        assertTrue(BuildConfig.GITHUB_REPO_URL.startsWith("https://github.com/"))
        assertTrue(BuildConfig.GITHUB_ISSUES_URL.startsWith("https://github.com/"))
        assertEquals("opensource", BuildConfig.ENV_NAME)
    }

    @Test
    fun releaseBuildHasDisabledDebugToolsAndNoMockEngine() {
        if (!BuildConfig.DEBUG) {
            assertFalse(BuildConfig.ENABLE_DEBUG_TOOLS)
            assertFalse(EngineBindings.supportsMockEngine)
            val disabled = DisabledGenerationEngine()
            assertEquals(EngineType.DISABLED, disabled.engineType)
            assertFalse(disabled.isAvailable)
        }
    }
}
