package com.timereceipt.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceholderTest {

    @Test
    fun describe_containsPlaceholderText() {
        assertTrue(Placeholder.describe().contains(Placeholder.PLACEHOLDER_TEXT))
    }

    @Test
    fun appName_isTimeReceipt() {
        assertEquals("时间小票", Placeholder.APP_NAME)
    }
}
