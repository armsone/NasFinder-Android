package com.armsone.nasfinder.ui

import com.armsone.nasfinder.data.PrivacyMode
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieEditOwnerTest {
    @Test
    fun pendingEditsRequireTheOriginalProjectAndUninterruptedPrivacyMode() {
        val initialMode = PrivacyMode.isActive
        try {
            PrivacyMode.setActive(false)
            val project = TrailerSession(File("work/first"), draftId = "first")
            val pending = project.movieEditOwner()
            assertTrue(pending.matches(project.copy(revision = 5)))
            assertFalse(pending.matches(project.copy(directory = File("work/other"))))
            assertFalse(pending.matches(project.copy(draftId = "other")))
            assertFalse(pending.matches(project.copy(originPrivate = true)))

            PrivacyMode.setActive(true)
            val privateProject = project.copy(originPrivate = true)
            val privatePending = privateProject.movieEditOwner()
            assertTrue(privatePending.matches(privateProject))
            assertFalse(pending.matches(project))

            PrivacyMode.setActive(false)
            assertFalse(privatePending.matches(privateProject))
            assertFalse(pending.matches(project))
            assertTrue(project.movieEditOwner().matches(project))
        } finally {
            PrivacyMode.setActive(initialMode)
        }
    }
}
