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
    fun baseUrlAndAppLinkAreHttpsAndMatchFlavor() {
        assertTrue(BuildConfig.CLOUD_BASE_URL.startsWith("https://"))
        assertEquals("/app/auth/callback", BuildConfig.APP_LINK_PATH)
        if (BuildConfig.ENV_NAME == "production") {
            assertEquals("https://sondy.fasite.cc", BuildConfig.CLOUD_BASE_URL)
            assertEquals("sondy.fasite.cc", BuildConfig.APP_LINK_HOST)
        } else {
            assertEquals("https://sondy-staging.fasite.cc", BuildConfig.CLOUD_BASE_URL)
            assertEquals("sondy-staging.fasite.cc", BuildConfig.APP_LINK_HOST)
        }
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
