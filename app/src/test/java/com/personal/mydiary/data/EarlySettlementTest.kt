package com.personal.mydiary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlySettlementTest {
    private val loan = Loan(id = 3, name = "Car loan", openingBalance = 500_000_00, annualRate = 12.0, installment = 20_000_00, firstDueDate = 0)

    @Test
    fun settlingClearsTheLoanAndKeepsTheFeeApart() {
        val paid = listOf(MoneyTxn(kind = TxnKind.LOAN_PAYMENT, date = 1, amount = 20_000_00, interestPart = 5_000_00, accountId = 1, loanId = 3))
        val owed = loan.balance(paid)
        assertEquals(485_000_00L, owed)

        val entries = loan.earlySettlement(owed, payoff = 487_500_00, fee = 9_700_00, accountId = 2, date = 40)
        val all = paid + entries
        assertEquals(0L, loan.balance(all))
        assertEquals(7_500_00L, loan.interestPaid(all))
        assertEquals(9_700_00L, loan.feesPaid(all))
        assertTrue(entries.all { it.accountId == 2L && it.date == 40L && it.loanId == 3L })
        // The fee is a cost, so it doesn't push the next installment date along.
        assertEquals(TxnKind.FEE, entries[1].kind)
    }

    @Test
    fun noFeeEntryWhenThereIsNoFee() {
        val entries = loan.earlySettlement(owed = 100_00, payoff = 100_00, fee = 0, accountId = 1, date = 5)
        assertEquals(1, entries.size)
        assertEquals(0L, entries[0].interestPart)
    }
}
