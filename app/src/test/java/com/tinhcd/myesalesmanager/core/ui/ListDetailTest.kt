package com.tinhcd.myesalesmanager.core.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.theme.MyeSalesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The window decides: a tablet in landscape gets the list and the item side
 * by side, a phone the list alone with each item on its own screen. The size
 * comes from Robolectric's qualifiers, read the way the app reads it.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class ListDetailTest {

    @get:Rule
    val compose = createComposeRule()

    private var openedAlone: String? = null
    private var closed = 0

    private val nothingOpen: String =
        ApplicationProvider.getApplicationContext<Application>().getString(R.string.list_detail_pick)

    private fun show() = compose.setContent {
        MyeSalesTheme {
            ListDetail(
                list = { open ->
                    Column {
                        listOf("a", "b").forEach { id -> Text("item $id", Modifier.clickable { open(id) }) }
                    }
                },
                detail = { id, close ->
                    Column {
                        Text("detail $id")
                        Text("close", Modifier.clickable(onClick = close))
                    }
                },
                openAlone = { openedAlone = it },
                onClose = { closed++ },
            )
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `on a wide screen an item opens beside the list, and closing it reloads the list`() {
        show()
        compose.onNodeWithText(nothingOpen).assertIsDisplayed()

        compose.onNodeWithText("item b").performClick()
        compose.onNodeWithText("detail b").assertIsDisplayed()
        compose.onNodeWithText("item a").assertIsDisplayed()
        assertNull(openedAlone)

        compose.onNodeWithText("item a").performClick()
        compose.onNodeWithText("detail a").assertIsDisplayed()

        compose.onNodeWithText("close").performClick()
        compose.onNodeWithText("detail a").assertDoesNotExist()
        compose.onNodeWithText("detail b").assertDoesNotExist()
        compose.onNodeWithText(nothingOpen).assertIsDisplayed()
        assertEquals(1, closed)
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp")
    fun `on a phone an item opens as its own screen`() {
        show()
        compose.onNodeWithText("item a").performClick()

        assertEquals("a", openedAlone)
        compose.onNodeWithText("detail a").assertDoesNotExist()
        compose.onNodeWithText(nothingOpen).assertDoesNotExist()
    }
}
