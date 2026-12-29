package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.ModelRef
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelPresentationTest {
    @Test fun effortUsesOnlyAdvertisedWireValues() {
        assertEquals(listOf("medium", "X_HIGH", "max"),
            availableEfforts(listOf("", "medium", "Medium", "X_HIGH", "max", "ULTRA")))
        assertEquals(emptyList<String>(), availableEfforts(emptyList()))
    }
    @Test fun providerAndCapabilitiesAreNeverInferredFromInitialsOrNegativeFlags() {
        val model = ModelRef("image-looking-name", "chat")
        assertEquals("", modelSubtitle(model))
        assertEquals("Provider", modelSubtitle(model.copy(provider = "Provider",
            capabilities = Json.parseToJsonElement("""{"vision":false,"notes":"image"}"""))))
        assertEquals("Provider · 多模态", modelSubtitle(model.copy(provider = "Provider",
            capabilities = Json.parseToJsonElement("""["vision"]"""))))
    }
}
