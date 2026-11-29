package com.personal.mydiary.data

import com.personal.mydiary.ui.screens.balance
import org.junit.Assert.assertEquals
import org.junit.Test

class RunningBalanceTest {
    private val card = Account(id = 2, name = "Card", type = AccountType.CREDIT_CARD, openingBalance = -1_000_00)

    @Test
    fun balanceAfterEachEntryOldestFirst() {
        val txns = listOf(
            // Listed newest first, like the database gives them.
            MoneyTxn(id = 4, kind = TxnKind.CARD_PAYMENT, date = 12, time = "10:00", amount = 3_000_00, accountId = 2, counterAccountId = 1),
            MoneyTxn(id = 3, kind = TxnKind.INTEREST, date = 10, amount = 50_00, accountId = 2),
            MoneyTxn(id = 2, kind = TxnKind.EXPENSE, date = 10, time = "09:00", amount = 890_00, accountId = 2),
            MoneyTxn(id = 5, kind = TxnKind.EXPENSE, date = 11, amount = 99_00, accountId = 1),
            MoneyTxn(id = 1, kind = TxnKind.REFUND, date = 9, amount = 100_00, accountId = 2),
        )
        val b = card.runningBalances(txns)
        assertEquals(-900_00L, b[1])
        // No time sorts before a timed entry on the same day.
        assertEquals(-950_00L, b[3])
        assertEquals(-1_840_00L, b[2])
        assertEquals(1_160_00L, b[4])
        assertEquals(null, b[5])
        assertEquals(card.balance(txns), b[4])
    }
}
