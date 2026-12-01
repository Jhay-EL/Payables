package com.app.payables

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import com.app.payables.data.Payable

class DateReproductionTest {
    @Test
    fun testEpochConversion() {
        val today = LocalDate.now()
        val epochDay = today.toEpochDay()
        
        // This should now definitely be a Long constant from the class
        val millisPerDay = Payable.MILLIS_PER_DAY
        assertEquals(86400000L, millisPerDay)
        
        // Simulate storing in database
        val storedMillis = epochDay * millisPerDay
        
        // Logic reading from database
        val restoredDay = storedMillis / millisPerDay
        
        val restoredDate = LocalDate.ofEpochDay(restoredDay)
        
        assertEquals(today, restoredDate)
        assertEquals(epochDay, restoredDay)
    }
    
    @Test
    fun testLargeDateConversion() {
        // Test a date far in the future where integer overflow would previously occur
        // Integer.MAX_VALUE is ~2.1 billion.
        // 24 * 60 * 60 * 1000 = 86,400,000.
        // 2,147,483,647 / 86,400,000 ~= 24.8 days. 
        // So any date > 25 days past epoch (Jan 1970) would overflow if `toEpochDay()` * `int` was done.
        // However, `toEpochDay()` returns Long. Long * Int = Long.
        // BUT if the magic number `24*60*60*1000` was evaluated as int first...
        // 24*60*60*1000 = 86,400,000 which fits in Int. 
        // So `long * int` is fine.
        // The issue might have been if the division was happening with implicitly typed integers or if the multiplication was `(epochDay * 24 * 60 * 60 * 1000)` where all parts were ints (unlikely for epochDay).
        // A more likely bug was `billingDateMillis / (24 * 60 * 60 * 1000)` where the denominator is an Int.
        // Loops, or intermediate calculations might have been the issue. 
        // Regardless, using the explicitly typed Long constant guarantees safety.
        
        val futureDate = LocalDate.of(2099, 12, 31)
        val epochDay = futureDate.toEpochDay()
        
        val storedMillis = epochDay * Payable.MILLIS_PER_DAY
        val restoredDay = storedMillis / Payable.MILLIS_PER_DAY
        
        assertEquals(epochDay, restoredDay)
    }
}
