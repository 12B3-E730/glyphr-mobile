package com.glyphrstudio.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreSmokeTest {
    @Test
    fun coreLoads() {
        assertEquals(2, CoreInfo.SCHEMA_VERSION)
    }
}
