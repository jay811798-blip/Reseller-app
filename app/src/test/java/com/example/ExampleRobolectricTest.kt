package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.remote.MikrotikClient
import com.example.data.remote.MikrotikResult
import com.example.data.remote.MikrotikSystemInfo
import com.example.data.remote.OkHttpMikrotikClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import com.example.data.repository.VoucherRepository
import com.example.util.StorageHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private class FakeMikrotikClient : MikrotikClient {
        data class CreatedUserCall(
            val routerIp: String,
            val username: String,
            val password: String,
            val server: String,
            val profile: String,
            val voucherCode: String,
            val comment: String
        )

        var shouldFailConnection = false
        var shouldFailUserCreation = false
        val createdUsers = mutableListOf<CreatedUserCall>()

        override suspend fun testConnection(
            routerIp: String,
            username: String,
            password: String
        ): MikrotikResult<MikrotikSystemInfo> {
            return if (shouldFailConnection) {
                MikrotikResult.Error("Router unreachable")
            } else {
                MikrotikResult.Success(
                    MikrotikSystemInfo(
                        boardName = "hEX",
                        version = "7.14.2",
                        platform = "MikroTik"
                    )
                )
            }
        }

        override suspend fun createHotspotVoucherUser(
            routerIp: String,
            username: String,
            password: String,
            server: String,
            profile: String,
            voucherCode: String,
            comment: String
        ): MikrotikResult<Unit> {
            if (shouldFailUserCreation) {
                return MikrotikResult.Error("Could not reach MikroTik at $routerIp")
            }
            createdUsers.add(
                CreatedUserCall(
                    routerIp = routerIp,
                    username = username,
                    password = password,
                    server = server,
                    profile = profile,
                    voucherCode = voucherCode,
                    comment = comment
                )
            )
            return MikrotikResult.Success(Unit)
        }
    }

    private lateinit var database: AppDatabase
    private lateinit var authRepository: AuthRepository
    private lateinit var fakeMikrotikClient: FakeMikrotikClient
    private lateinit var voucherRepository: VoucherRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        authRepository = AuthRepository(database = database)
        fakeMikrotikClient = FakeMikrotikClient()
        voucherRepository = VoucherRepository(
            database = database,
            mikrotikClient = fakeMikrotikClient
        )
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Hotspot Voucher", appName)
    }

    @Test
    fun `default admin is seeded and can log in`() = runTest {
        authRepository.ensureDefaultAdminSeeded()

        val adminState = authRepository.adminFlow.first()
        assertEquals("09000000000", adminState?.mobileNumber)
        assertTrue(adminState?.isDefaultPassword == true)

        val loginSuccess = authRepository.loginAdmin("09000000000", "admin1234")
        assertTrue(loginSuccess is AuthResult.Success)

        val wrongPassword = authRepository.loginAdmin("09000000000", "wrongpass")
        assertTrue(wrongPassword is AuthResult.Error)
    }

    @Test
    fun `updating admin credentials disables default password helper and requires new credentials`() = runTest {
        authRepository.ensureDefaultAdminSeeded()

        val updateResult = authRepository.updateAdminCredentials("09171234567", "securePass99")
        assertTrue(updateResult is AuthResult.Success)

        val updatedAdmin = authRepository.adminFlow.first()
        assertEquals("09171234567", updatedAdmin?.mobileNumber)
        assertFalse(updatedAdmin?.isDefaultPassword == true)

        val oldLogin = authRepository.loginAdmin("09000000000", "admin1234")
        assertTrue(oldLogin is AuthResult.Error)

        val newLogin = authRepository.loginAdmin("09171234567", "securePass99")
        assertTrue(newLogin is AuthResult.Success)
    }

    @Test
    fun `reseller registration requires valid unused activation code and marks it used`() = runTest {
        val invalidCodeResult = authRepository.registerReseller(
            fullName = "Maria Santos",
            mobileNumber = "09189998888",
            password = "pass1234",
            activationCode = "RES-FAKE"
        )
        assertTrue(invalidCodeResult is AuthResult.Error)
        assertEquals(
            AuthRepository.INVALID_ACTIVATION_CODE_MESSAGE,
            (invalidCodeResult as AuthResult.Error).message
        )

        val generateResult = authRepository.generateActivationCodes(count = 2, presetCommissionRate = 10.0)
        assertTrue(generateResult is AuthResult.Success)
        val generated = (generateResult as AuthResult.Success).data
        val codeToRedeem = generated.first().code

        val registerResult = authRepository.registerReseller(
            fullName = "Maria Santos",
            mobileNumber = "09189998888",
            password = "pass1234",
            activationCode = " ${codeToRedeem.lowercase()} "
        )
        assertTrue(registerResult is AuthResult.Success)
        val created = (registerResult as AuthResult.Success).data
        assertEquals(10.0, created.commissionRate, 0.001)

        val codesInDb = authRepository.activationCodesFlow.first()
        val redeemedCode = codesInDb.first { it.code == codeToRedeem }
        assertTrue(redeemedCode.isUsed)
        assertEquals(created.id, redeemedCode.usedByResellerId)
        assertNotNull(redeemedCode.usedAt)

        val reuseResult = authRepository.registerReseller(
            fullName = "Juan Cruz",
            mobileNumber = "09175554444",
            password = "pass5678",
            activationCode = codeToRedeem
        )
        assertTrue(reuseResult is AuthResult.Error)
    }

    @Test
    fun `mikrotik unreachable keeps order pending and approval creates 6-char mikhmon vouchers and pdf`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        voucherRepository.ensureDefaultsSeeded()

        val saveMikrotik = voucherRepository.saveMikrotikSettings(
            routerIp = "192.168.88.1",
            username = "admin",
            password = "routerpass",
            hotspotHeaderName = "SanRamon",
            hotspotServer = "all",
            voucherCodeLength = 6,
            voucherCodeCharset = AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC
        )
        assertTrue(saveMikrotik is AuthResult.Success)
        assertEquals("http://192.168.88.1", OkHttpMikrotikClient.normalizeBaseUrl("192.168.88.1/"))

        val testConn = voucherRepository.testMikrotikConnection("192.168.88.1", "admin", "routerpass")
        assertTrue(testConn is AuthResult.Success)
        assertEquals("hEX", (testConn as AuthResult.Success).data.boardName)

        // Default promos seeded
        val promos = voucherRepository.activePromosFlow.first()
        assertEquals(3, promos.size)
        val oneDayPromo = promos.first { it.price == 20.0 }

        // Register reseller & set commission to 20%
        val code = (authRepository.generateActivationCodes(1, 0.0) as AuthResult.Success).data.first().code
        val reseller = (authRepository.registerReseller(
            fullName = "Mahin Reyes",
            mobileNumber = "09171112222",
            password = "pass1234",
            activationCode = code
        ) as AuthResult.Success).data

        voucherRepository.updateResellerCommission(reseller.id, 20.0)

        val orderResult = voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = oneDayPromo.id,
            quantity = 10,
            gcashRefNumber = "901234567890",
            receiptImagePath = null
        )
        assertTrue(orderResult is AuthResult.Success)
        val pendingOrder = (orderResult as AuthResult.Success).data
        assertEquals(160.0, pendingOrder.netAmountToPay, 0.001)

        // When MikroTik is unreachable, approval fails and keeps order PENDING
        fakeMikrotikClient.shouldFailUserCreation = true
        val failedApprove = voucherRepository.approveOrderAndGenerateTickets(pendingOrder.id)
        assertTrue(failedApprove is AuthResult.Error)
        val stillPending = database.voucherOrderDao().getOrderById(pendingOrder.id)
        assertEquals(VoucherOrderEntity.STATUS_PENDING, stillPending?.status)

        // When MikroTik succeeds, 10 unique 6-char codes are pushed with Mikhmon comment
        fakeMikrotikClient.shouldFailUserCreation = false
        val approveResult = voucherRepository.approveOrderAndGenerateTickets(pendingOrder.id)
        assertTrue(approveResult is AuthResult.Success)
        val approvedOrder = (approveResult as AuthResult.Success).data
        assertEquals(VoucherOrderEntity.STATUS_APPROVED, approvedOrder.status)
        assertEquals("SanRamon", approvedOrder.hotspotHeaderName)

        val todayStr = SimpleDateFormat("MM.dd.yy", Locale.US)
            .format(Date(approvedOrder.approvedAt!!))
        val expectedComment = "vc-${approvedOrder.id}-$todayStr-Mahin"
        assertEquals(expectedComment, approvedOrder.mikrotikComment)

        assertEquals(10, fakeMikrotikClient.createdUsers.size)
        fakeMikrotikClient.createdUsers.forEach { call ->
            assertEquals("all", call.server)
            assertEquals("1day-20php", call.profile)
            assertEquals(6, call.voucherCode.length)
            assertTrue(call.voucherCode.all { it.isUpperCase() || it.isDigit() })
            assertEquals(expectedComment, call.comment)
        }

        val codes = approvedOrder.codesList()
        assertEquals(10, codes.size)
        assertEquals(10, codes.toSet().size)

        // Verify HTML & PDF stub export
        val html = StorageHelper.formatPrintableHtml(approvedOrder)
        assertTrue(html.contains("SanRamon"))
        assertTrue(html.contains("PHP 20.00"))
        assertTrue(html.contains(expectedComment))
        assertTrue(html.contains("[1]"))
        assertTrue(html.contains("[10]"))
        assertTrue(html.contains(codes.first()))

        val pdfExport = StorageHelper.exportVoucherStubPdfAndHtml(context, approvedOrder)
        if (pdfExport.isFailure) {
            throw AssertionError("PDF export failed: ${pdfExport.exceptionOrNull()?.stackTraceToString()}")
        }
        val exported = pdfExport.getOrThrow()
        assertTrue(exported.shareablePdfFile.exists())
        assertTrue(exported.shareablePdfFile.length() > 100)
        val pdfText = exported.shareablePdfFile.readText(Charsets.ISO_8859_1)
        assertTrue(pdfText.startsWith("%PDF-1."))
        assertTrue(pdfText.contains("%%EOF"))
        assertTrue(pdfText.contains("SanRamon"))
        assertTrue(pdfText.contains("PHP 20.00"))
        assertTrue(pdfText.contains(codes.first()))
    }
}
