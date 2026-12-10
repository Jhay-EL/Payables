package com.app.payables.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityCredentialHasherTest {

    @Test
    fun hashAndVerify_matchesCorrectCredentialAndRejectsWrongOnes() {
        val (hash, salt) = SecurityCredentialHasher.hashCredential("2580")

        assertTrue(SecurityCredentialHasher.verifyCredential("2580", hash, salt))
        assertFalse(SecurityCredentialHasher.verifyCredential("2581", hash, salt))
        assertFalse(SecurityCredentialHasher.verifyCredential("", hash, salt))
    }

    @Test
    fun hashCredential_usesUniqueSaltPerInvocation() {
        val (hash1, salt1) = SecurityCredentialHasher.hashCredential("secret-pass")
        val (hash2, salt2) = SecurityCredentialHasher.hashCredential("secret-pass")

        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)
        assertTrue(SecurityCredentialHasher.verifyCredential("secret-pass", hash1, salt1))
        assertTrue(SecurityCredentialHasher.verifyCredential("secret-pass", hash2, salt2))
    }

    @Test
    fun pinPasswordAndPatternValidation_enforcesConstraints() {
        assertFalse(SecurityCredentialHasher.isValidPin("123"))
        assertFalse(SecurityCredentialHasher.isValidPin("123456789"))
        assertFalse(SecurityCredentialHasher.isValidPin("12a4"))
        assertTrue(SecurityCredentialHasher.isValidPin("1234"))
        assertTrue(SecurityCredentialHasher.isValidPin("12345678"))

        assertFalse(SecurityCredentialHasher.isValidPassword("abc"))
        assertFalse(SecurityCredentialHasher.isValidPassword("    "))
        assertTrue(SecurityCredentialHasher.isValidPassword("p@ssw0rd"))

        assertFalse(SecurityCredentialHasher.isValidPattern(listOf(0, 1, 2)))
        assertFalse(SecurityCredentialHasher.isValidPattern(listOf(0, 1, 2, 1)))
        assertFalse(SecurityCredentialHasher.isValidPattern(listOf(0, 1, 2, 9)))
        assertTrue(SecurityCredentialHasher.isValidPattern(listOf(0, 1, 2, 5)))
    }

    @Test
    fun expandPatternSegment_insertsUnvisitedCollinearIntermediateDot() {
        assertEquals(listOf(1, 2), SecurityCredentialHasher.expandPatternSegment(0, 2, setOf(0)))
        assertEquals(listOf(4, 8), SecurityCredentialHasher.expandPatternSegment(0, 8, setOf(0)))
        assertEquals(listOf(4, 6), SecurityCredentialHasher.expandPatternSegment(2, 6, setOf(2)))
        assertEquals(listOf(2), SecurityCredentialHasher.expandPatternSegment(0, 2, setOf(0, 1)))
        assertEquals(listOf(5), SecurityCredentialHasher.expandPatternSegment(0, 5, setOf(0)))
    }
}
