package com.akira.island.service

import org.junit.Assert.*
import org.junit.Test

class PaymentRulesTest {
    @Test fun `whole zeros are significant and decimal zeros are not`() {
        assertNotEquals(PaymentRules.amountKey("5 ₽"), PaymentRules.amountKey("50 ₽"))
        assertNotEquals(PaymentRules.amountKey("50 ₽"), PaymentRules.amountKey("500 ₽"))
        assertEquals(PaymentRules.amountKey("500 ₽"), PaymentRules.amountKey("500,00 RUB"))
        assertEquals(PaymentRules.amountKey("1 250,50 руб."), PaymentRules.amountKey("RUB 1250.50"))
    }

    @Test fun `currencies remain distinct`() {
        assertNotEquals(PaymentRules.amountKey("500 ₽"), PaymentRules.amountKey("500 BYN"))
        assertNotEquals(PaymentRules.amountKey("$12.50"), PaymentRules.amountKey("€12.50"))
        assertEquals(PaymentRules.amountKey("Rp 50.000"), PaymentRules.amountKey("50000 IDR"))
    }

    @Test fun `historical notification cannot follow a later payment screen`() {
        assertFalse(PaymentRules.followsReady(1000, 2000, 10_500, 10_000, 180_000))
        assertTrue(PaymentRules.followsReady(2001, 2000, 10_500, 10_000, 180_000))
        assertFalse(PaymentRules.followsReady(2001, 2000, 190_000, 10_000, 180_000))
        assertFalse(PaymentRules.followsReady(2001, 2000, 10_500, 0, 180_000))
    }

    @Test fun `screen and notification coalesce but next same price purchase is allowed`() {
        val dedupe = PaymentDeduplicator()
        assertFalse(dedupe.duplicate("500 ₽", "screen:wallet:1", 1, 1000))
        assertTrue(dedupe.duplicate("500,00 RUB", "notification:bank:1", 1, 1100))
        assertFalse(dedupe.duplicate("500 ₽", "screen:wallet:2", 2, 2000))
        assertFalse(dedupe.duplicate("50 ₽", "notification:bank:2", 2, 2100))
    }

    @Test fun `repeated event is suppressed but independent bank events are not`() {
        val dedupe = PaymentDeduplicator()
        assertFalse(dedupe.duplicate("500 ₽", "notification:key:100", 0, 1000))
        assertTrue(dedupe.duplicate("500 ₽", "notification:key:100", 0, 1100))
        assertFalse(dedupe.duplicate("500 ₽", "notification:key:200", 0, 2000))
        assertFalse(dedupe.duplicate("500 ₽", "notification:key:100", 0, 182_000))
    }

    @Test fun `success requires confirmation and failure overrides positive substring`() {
        assertTrue(PayScreenParser.paid("Оплата прошла"))
        assertTrue(PayScreenParser.paid("Аплата выканана"))
        assertFalse(PayScreenParser.paid("Оплата не прошла"))
        assertFalse(PayScreenParser.paid("Payment unsuccessful"))
        assertFalse(PayScreenParser.paid("Поднесите телефон к терминалу"))
        assertFalse(PayScreenParser.paid("Баланс 500 BYN"))
    }

    @Test fun `amount extraction does not use card suffix as purchase amount`() {
        assertEquals("500 ₽", PayScreenParser.amount("Перевод на 500 ₽, счет карты *2067. Доступно 503,35 ₽"))
        assertEquals("12.50 USD", PayScreenParser.amount("Карта *1234. Покупка 12.50 USD"))
        assertTrue(PayScreenParser.ready("Для оплаты поднесите телефон к терминалу"))
    }

    @Test fun `hint on open never fires for games with an HCE service`() {
        // Yalla Ludo declares a card-emulation service through an SDK — not a payment app.
        assertFalse(PayMonitor.hintOnOpen("com.yalla.yallagames", setOf("com.yalla.yallagames")))
        assertFalse(PayMonitor.hintOnOpen("com.yallagames.hd", setOf("com.yallagames.hd")))
        assertFalse(PayMonitor.hintOnOpen("com.example.game", setOf("com.example.game")))
        assertFalse(PayMonitor.hintOnOpen("com.example.game", emptySet()))
    }

    @Test fun `hint on open still fires for real payment apps`() {
        assertTrue(PayMonitor.hintOnOpen("com.google.android.apps.walletnfcrel", emptySet()))
        assertTrue(PayMonitor.hintOnOpen("com.samsung.android.spay", emptySet()))
        assertTrue(PayMonitor.hintOnOpen("com.example.wallet", setOf("com.example.wallet")))
        assertFalse(PayMonitor.hintOnOpen("com.example.wallet", emptySet()))
        // Removed foreign payment apps no longer count.
        assertFalse(PayMonitor.hintOnOpen("ru.nspk.mirpay", setOf("ru.nspk.mirpay")))
    }

    @Test fun `hint on open does not fire for QR wallets like JazzCash`() {
        // JazzCash/Easypaisa pay by QR — no "hold near reader" just for opening them.
        assertFalse(PayMonitor.hintOnOpen("com.techlogix.mobilinkcustomer", emptySet()))
        assertFalse(PayMonitor.hintOnOpen("pk.com.telenor.phoenix", emptySet()))
        assertFalse(PayMonitor.hintOnOpen("com.sadapay.app", emptySet()))
        assertFalse(PayMonitor.hintOnOpen("com.nayapay.app", emptySet()))
    }

    @Test fun `pakistani rupee amounts are recognised`() {
        assertEquals(PaymentRules.amountKey("Rs. 500"), PaymentRules.amountKey("500 PKR"))
        assertEquals(PaymentRules.amountKey("PKR 1,000"), PaymentRules.amountKey("1000 Rs"))
        assertNotEquals(PaymentRules.amountKey("500 PKR"), PaymentRules.amountKey("500 USD"))
        assertEquals("Rs. 1,000", PayScreenParser.amount("Paid Rs. 1,000 to Ahmed"))
        assertEquals("PKR 500", PayScreenParser.amount("PKR 500 debited from your account"))
        assertEquals("500 PKR", PayScreenParser.amount("You paid 500 PKR"))
        assertTrue(PayScreenParser.paid("Transaction successful"))
        // No thousands separator: the whole number must be taken, not just its first group.
        assertEquals("Rs. 1000", PayScreenParser.amount("Rs. 1000 debited from your account"))
        assertEquals("PKR 10000", PayScreenParser.amount("PKR 10000 debited from your account"))
        assertEquals(PaymentRules.amountKey("Rs500"), PaymentRules.amountKey("500 PKR"))
        assertEquals(PaymentRules.amountKey("500rs"), PaymentRules.amountKey("PKR 500"))
    }
}
