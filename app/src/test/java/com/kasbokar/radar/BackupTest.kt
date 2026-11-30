package com.kasbokar.radar

import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private fun sample() = BackupData(
        projects = listOf(Project(id = 1, name = "پروژهٔ سایت", stagesJson = encodeChecklist(listOf(CheckItem("طراحی", true))))),
        tasks = listOf(Task(id = 2, title = "تماس با بانک", projectId = 1, dueDate = 1_700_000_000_000)),
        opportunities = listOf(Opportunity(id = 3, name = "فروش آنلاین", estIncome = 20_000_000)),
        memory = listOf(MemoryItem(id = 4, title = "رمز وای‌فای", body = "😀 متن فارسی", favorite = true)),
        finance = listOf(FinanceRecord(id = 5, kind = FinKind.DEBT, title = "قسط", amount = 4_000_000, settled = false)),
        goals = listOf(Goal(id = 6, title = "مطالعه", streak = 4)),
        decisions = listOf(Decision(id = 7, title = "خرید ماشین", optionsJson = encodeOptions(listOf(DecisionOption("پراید"))))),
        activity = listOf(Activity(id = 8, kind = "create", entity = "task", text = "x")),
        settings = mapOf("currency" to "تومان", "weights" to "{}"),
    )

    @Test fun plainRoundTrip() {
        val d = sample()
        val text = BackupCodec.encode(d)
        assertFalse(BackupCodec.isEncrypted(text))
        assertEquals(d, BackupCodec.decode(text))
        assertEquals(7, d.count)
    }

    @Test fun encryptedRoundTrip() {
        val d = sample()
        val text = BackupCodec.encode(d, "رمز-قوی-123")
        assertTrue(BackupCodec.isEncrypted(text))
        assertFalse(text.contains("پروژهٔ سایت"))
        assertFalse(text.contains("تماس با بانک"))
        assertEquals(d, BackupCodec.decode(text, "رمز-قوی-123"))
    }

    @Test fun wrongOrMissingPasswordFails() {
        val text = BackupCodec.encode(sample(), "secret1")
        assertThrows(BackupException::class.java) { BackupCodec.decode(text, "secret2") }
        assertThrows(BackupException::class.java) { BackupCodec.decode(text, null) }
    }

    @Test fun garbageIsRejected() {
        assertThrows(BackupException::class.java) { BackupCodec.decode("not json") }
        assertThrows(BackupException::class.java) { BackupCodec.decode("{\"format\":\"other\"}") }
        assertThrows(BackupException::class.java) { BackupCodec.decode("{\"format\":\"radar-backup\",\"schema\":9}") }
    }

    @Test fun pinHash() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("1234", salt)
        assertTrue(PinHasher.verify("1234", salt, h)); assertFalse(PinHasher.verify("4321", salt, h))
        assertNotEquals(h, PinHasher.hash("1234", PinHasher.newSalt()))
    }
}
