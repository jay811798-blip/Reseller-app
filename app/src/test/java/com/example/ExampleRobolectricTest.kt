package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.remote.MikrotikClient
import com.example.data.remote.MikrotikResult
import com.example.data.remote.MikrotikSystemInfo
import com.example.data.remote.OkHttpMikrotikClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import com.example.data.repository.CartItemRequest
import com.example.data.repository.MonthYearKey
import com.example.data.repository.PromoDraft
import com.example.data.repository.VoucherRepository
import com.example.util.EscPosThermalPrinter
import com.example.util.StorageHelper
import com.example.util.ThermalPaperWidth
import java.io.File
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
            val comment: String,
            val apiMode: String = BarangayEntity.API_MODE_REST
        )

        var shouldFailConnection = false
        var shouldFailUserCreation = false
        val createdUsers = mutableListOf<CreatedUserCall>()
        val testedEndpoints = mutableListOf<Pair<String, String>>()

        override suspend fun testConnection(
            routerIp: String,
            username: String,
            password: String
        ): MikrotikResult<MikrotikSystemInfo> {
            testedEndpoints.add(routerIp to BarangayEntity.API_MODE_REST)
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

        override suspend fun testConnectionWithMode(
            routerHostPort: String,
            username: String,
            password: String,
            apiMode: String
        ): MikrotikResult<MikrotikSystemInfo> {
            testedEndpoints.add(routerHostPort to apiMode)
            return if (shouldFailConnection) {
                MikrotikResult.Error("Router unreachable at $routerHostPort ($apiMode)")
            } else {
                MikrotikResult.Success(
                    MikrotikSystemInfo(
                        boardName = "hEX",
                        version = "7.15.3",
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
            return createHotspotVoucherUserWithMode(
                routerHostPort = routerIp,
                username = username,
                password = password,
                server = server,
                profile = profile,
                voucherCode = voucherCode,
                comment = comment,
                apiMode = BarangayEntity.API_MODE_REST
            )
        }

        override suspend fun createHotspotVoucherUserWithMode(
            routerHostPort: String,
            username: String,
            password: String,
            server: String,
            profile: String,
            voucherCode: String,
            comment: String,
            apiMode: String
        ): MikrotikResult<Unit> {
            if (shouldFailUserCreation) {
                return MikrotikResult.Error("Could not reach MikroTik at $routerHostPort")
            }
            createdUsers.add(
                CreatedUserCall(
                    routerIp = routerHostPort,
                    username = username,
                    password = password,
                    server = server,
                    profile = profile,
                    voucherCode = voucherCode,
                    comment = comment,
                    apiMode = apiMode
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

    private fun createSampleReceiptPath(fileName: String = "receipt_sample.jpg"): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, fileName)
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        return file.absolutePath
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
            receiptImagePath = createSampleReceiptPath("receipt_mahin.jpg")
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

    @Test
    fun `sample barangays and resellers are seeded with pending queue and monthly summary`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        val barangays = voucherRepository.allBarangaysFlow.first()
        val resellers = voucherRepository.allResellersFlow.first()
        val orders = voucherRepository.allOrdersFlow.first()

        assertEquals(10, barangays.size)
        assertEquals(26, resellers.size)
        assertEquals(5, orders.count { it.status == VoucherOrderEntity.STATUS_PENDING })

        val firstReseller = resellers.first { it.originBarangay == "Brgy. Mapesay" }
        val firstResellerOrders = orders.filter { it.resellerId == firstReseller.id }
        val currentMonthSummary = VoucherRepository.computeMonthlySummary(
            orders = firstResellerOrders,
            month = MonthYearKey.current()
        )
        assertTrue(currentMonthSummary.ticketsBought > 0)
        assertTrue(currentMonthSummary.ticketsRedeemed <= currentMonthSummary.ticketsBought)
        assertEquals(
            currentMonthSummary.ticketsBought - currentMonthSummary.ticketsRedeemed,
            currentMonthSummary.ticketsRemaining
        )
        assertEquals(
            VoucherRepository.roundCurrency(
                currentMonthSummary.grossSales - currentMonthSummary.resellerCommission
            ),
            currentMonthSummary.netAdminShare,
            0.01
        )
    }

    @Test
    fun `barangay tunnel router 8728 origin activation code approval and rejection flow`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        assertEquals("tunnel2.mozitechsvc.com" to 53760, OkHttpMikrotikClient.parseHostAndPort("tunnel2.mozitechsvc.com:53760"))
        assertEquals("10.10.10.1" to 8728, OkHttpMikrotikClient.parseHostAndPort("10.10.10.1"))

        val addBarangayResult = voucherRepository.addBarangay(
            name = "Brgy. Kalayaan",
            remoteHostPort = "tunnel9.mozitechsvc.com:53999",
            apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
            apiUsername = "voucher_hex",
            apiPassword = "secret",
            hotspotServer = "hotspot1",
            hotspotHeaderName = "R_WIFI",
            voucherCodeLength = 6
        )
        assertTrue(addBarangayResult is AuthResult.Success)
        val barangay = (addBarangayResult as AuthResult.Success).data
        assertEquals("Brgy. Kalayaan", barangay.originLabel)

        val testResult = voucherRepository.testBarangayConnection(
            barangayId = barangay.id,
            remoteHostPort = barangay.remoteHostPort,
            apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
            username = barangay.apiUsername,
            password = barangay.apiPassword
        )
        assertTrue(testResult is AuthResult.Success)
        assertEquals(
            "tunnel9.mozitechsvc.com:53999" to BarangayEntity.API_MODE_ROUTEROS_8728,
            fakeMikrotikClient.testedEndpoints.last()
        )

        val updatedBarangay = database.barangayDao().getBarangayById(barangay.id)
        assertEquals(BarangayEntity.STATUS_ONLINE, updatedBarangay?.connectionStatus)

        val codeResult = authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 25.0,
            barangayId = barangay.id,
            originBarangay = barangay.originLabel,
            createdBy = "Admin"
        )
        assertTrue(codeResult is AuthResult.Success)
        val generatedCode = (codeResult as AuthResult.Success).data.first()
        assertEquals("Brgy. Kalayaan", generatedCode.originBarangay)
        assertEquals("Admin", generatedCode.createdBy)

        val resellerResult = authRepository.registerReseller(
            fullName = "Arjun Santos",
            mobileNumber = "09179990001",
            password = "pass1234",
            activationCode = generatedCode.code
        )
        assertTrue(resellerResult is AuthResult.Success)
        val reseller = (resellerResult as AuthResult.Success).data
        assertEquals(barangay.id, reseller.barangayId)
        assertEquals("Brgy. Kalayaan", reseller.originBarangay)
        assertEquals(25.0, reseller.commissionRate, 0.001)

        val promo10 = voucherRepository.activePromosFlow.first().first { it.price == 10.0 }
        val orderToApprove = (voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = promo10.id,
            quantity = 4,
            receiptImagePath = createSampleReceiptPath("receipt_kalayaan_1.jpg")
        ) as AuthResult.Success).data
        assertEquals("Brgy. Kalayaan", orderToApprove.originBarangay)
        assertEquals(30.0, orderToApprove.netAmountToPay, 0.001)

        val approveResult = voucherRepository.approveOrderAndGenerateTickets(orderToApprove.id)
        assertTrue(approveResult is AuthResult.Success)
        val approved = (approveResult as AuthResult.Success).data
        assertEquals("R_WIFI", approved.hotspotHeaderName)
        assertEquals(4, fakeMikrotikClient.createdUsers.size)
        fakeMikrotikClient.createdUsers.forEach { call ->
            assertEquals("tunnel9.mozitechsvc.com:53999", call.routerIp)
            assertEquals(BarangayEntity.API_MODE_ROUTEROS_8728, call.apiMode)
            assertEquals("hotspot1", call.server)
        }

        val orderToReject = (voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = promo10.id,
            quantity = 2,
            receiptImagePath = createSampleReceiptPath("receipt_kalayaan_2.jpg")
        ) as AuthResult.Success).data
        val rejectResult = voucherRepository.rejectOrder(orderToReject.id, "Unverified GCash ref")
        assertTrue(rejectResult is AuthResult.Success)
        val rejectedEntity = database.voucherOrderDao().getOrderById(orderToReject.id)
        assertEquals(VoucherOrderEntity.STATUS_REJECTED, rejectedEntity?.status)
        assertEquals("Unverified GCash ref", rejectedEntity?.rejectionReason)

        val resellerOrders = voucherRepository.observeOrdersForReseller(reseller.id).first()
        val report = VoucherRepository.computeMonthlySummary(resellerOrders, MonthYearKey.current())
        assertEquals(4, report.ticketsBought)
        assertEquals(40.0, report.grossSales, 0.01)
        assertEquals(10.0, report.resellerCommission, 0.01)
        assertEquals(1, report.promoBreakdown.size)
        assertEquals(4, report.promoBreakdown.first().ticketsCount)
        assertEquals(40.0, report.promoBreakdown.first().grossSales, 0.01)
        assertEquals(10.0, report.promoBreakdown.first().resellerCommission, 0.01)
    }

    @Test
    fun `per-barangay ticket prices and profiles drive reseller orders and monthly computations`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        val brgyA = (voucherRepository.addBarangay(
            name = "Brgy. Northside",
            remoteHostPort = "tunnel7.mozitechsvc.com:53901",
            apiMode = BarangayEntity.API_MODE_REST,
            apiUsername = "voucher_hex",
            apiPassword = "secret",
            hotspotServer = "all",
            hotspotHeaderName = "NORTH_WIFI",
            voucherCodeLength = 6,
            initialPromos = listOf(
                PromoDraft("2 Hours", 8.0, "2hrs-8php"),
                PromoDraft("1 Day", 25.0, "1day-25php")
            )
        ) as AuthResult.Success).data

        val brgyB = (voucherRepository.addBarangay(
            name = "Brgy. Southside",
            remoteHostPort = "tunnel8.mozitechsvc.com:53902",
            apiMode = BarangayEntity.API_MODE_REST,
            apiUsername = "voucher_hex",
            apiPassword = "secret",
            hotspotServer = "all",
            hotspotHeaderName = "SOUTH_WIFI",
            voucherCodeLength = 6,
            initialPromos = listOf(
                PromoDraft("1 Hour", 5.0, "1hr-5php")
            )
        ) as AuthResult.Success).data

        val promosAInitial = voucherRepository.observePromosForBarangay(brgyA.id).first()
        assertEquals(2, promosAInitial.size)

        // Add and edit promo on Brgy. Northside
        val addedPromo = (voucherRepository.savePromo(
            promoId = null,
            title = "3 Days VIP",
            price = 60.0,
            mikrotikProfile = "3days-60php",
            isActive = true,
            barangayId = brgyA.id
        ) as AuthResult.Success).data
        assertEquals(brgyA.id, addedPromo.barangayId)

        val editedPromo = (voucherRepository.savePromo(
            promoId = addedPromo.id,
            title = "3 Days Super",
            price = 65.0,
            mikrotikProfile = "3days-65php",
            isActive = true,
            barangayId = brgyA.id
        ) as AuthResult.Success).data
        assertEquals(brgyA.id, editedPromo.barangayId)
        assertEquals(65.0, editedPromo.price, 0.001)

        val promosB = voucherRepository.observeActivePromosForBarangay(brgyB.id).first()
        assertEquals(1, promosB.size)
        assertEquals(5.0, promosB.first().price, 0.001)

        // Register reseller linked to Brgy. Northside with 20% commission
        val codeA = (authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 20.0,
            barangayId = brgyA.id,
            originBarangay = brgyA.originLabel,
            createdBy = "Admin"
        ) as AuthResult.Success).data.first().code

        val resellerA = (authRepository.registerReseller(
            fullName = "Marco Diaz",
            mobileNumber = "09178889900",
            password = "pass1234",
            activationCode = codeA
        ) as AuthResult.Success).data

        // Ordering a promo from Brgy. Southside must be rejected for a Northside reseller
        val crossOrderResult = voucherRepository.submitOrder(
            resellerId = resellerA.id,
            promoId = promosB.first().id,
            quantity = 5,
            receiptImagePath = createSampleReceiptPath("receipt_cross.jpg")
        )
        assertTrue(crossOrderResult is AuthResult.Error)

        // Ordering Northside's ₱65 custom promo computes pricing & monthly summary from it
        val validOrder = (voucherRepository.submitOrder(
            resellerId = resellerA.id,
            promoId = editedPromo.id,
            quantity = 4,
            receiptImagePath = createSampleReceiptPath("receipt_north.jpg")
        ) as AuthResult.Success).data
        assertEquals(260.0, validOrder.totalPrice, 0.001)
        assertEquals(52.0, validOrder.discountAmount, 0.001)
        assertEquals(208.0, validOrder.netAmountToPay, 0.001)
        assertEquals("3days-65php", validOrder.mikrotikProfile)

        val approved = (voucherRepository.approveOrderAndGenerateTickets(validOrder.id) as AuthResult.Success).data
        assertEquals("NORTH_WIFI", approved.hotspotHeaderName)

        val ordersA = voucherRepository.observeOrdersForReseller(resellerA.id).first()
        val monthly = VoucherRepository.computeMonthlySummary(ordersA, MonthYearKey.current())
        assertEquals(4, monthly.ticketsBought)
        assertEquals(260.0, monthly.grossSales, 0.01)
        assertEquals(52.0, monthly.resellerCommission, 0.01)
        assertEquals("₱65 - 3 Days Super", monthly.promoBreakdown.first().promoTitle)

        // Delete promo removes only that promo from Brgy. Northside
        voucherRepository.deletePromo(editedPromo.id)
        val promosAAfterDelete = voucherRepository.observePromosForBarangay(brgyA.id).first()
        assertEquals(2, promosAAfterDelete.size)
    }

    @Test
    fun `order submission requires receipt screenshot and reseller can edit info and password`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        val barangays = voucherRepository.allBarangaysFlow.first()
        val firstBarangay = barangays[0]

        val code1 = (authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 15.0,
            barangayId = firstBarangay.id,
            originBarangay = firstBarangay.originLabel
        ) as AuthResult.Success).data.first().code
        val code2 = (authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 15.0,
            barangayId = firstBarangay.id,
            originBarangay = firstBarangay.originLabel
        ) as AuthResult.Success).data.first().code

        val reseller = (authRepository.registerReseller(
            fullName = "Carla Mendoza",
            mobileNumber = "09172223333",
            password = "oldPass123",
            activationCode = code1
        ) as AuthResult.Success).data

        // Second reseller to test mobile conflict validation
        authRepository.registerReseller(
            fullName = "Other Reseller",
            mobileNumber = "09174445555",
            password = "pass1234",
            activationCode = code2
        )

        val promo = voucherRepository.observeActivePromosForBarangay(firstBarangay.id).first().first()

        // Missing or blank receipt screenshot must be blocked
        val missingReceipt = voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = promo.id,
            quantity = 5,
            receiptImagePath = null
        )
        assertTrue(missingReceipt is AuthResult.Error)

        val blankReceipt = voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = promo.id,
            quantity = 5,
            receiptImagePath = "   "
        )
        assertTrue(blankReceipt is AuthResult.Error)

        // Attached receipt screenshot allows submission without any GCash ref number
        val receiptPath = createSampleReceiptPath("receipt_gcash_carla.png")
        val submitted = (voucherRepository.submitOrder(
            resellerId = reseller.id,
            promoId = promo.id,
            quantity = 5,
            receiptImagePath = receiptPath
        ) as AuthResult.Success).data
        assertEquals("", submitted.gcashRefNumber)
        assertEquals(receiptPath, submitted.receiptImagePath)
        assertEquals(VoucherOrderEntity.STATUS_PENDING, submitted.status)

        // Duplicate mobile must fail
        val duplicateMobile = authRepository.updateResellerInfo(
            resellerId = reseller.id,
            fullName = "Carla Updated",
            mobileNumber = "09174445555"
        )
        assertTrue(duplicateMobile is AuthResult.Error)

        // Valid info update changes only name and mobile while keeping barangay and commission locked
        val updatedInfo = (authRepository.updateResellerInfo(
            resellerId = reseller.id,
            fullName = "Carla M. Reyes",
            mobileNumber = "09176667777"
        ) as AuthResult.Success).data
        assertEquals("Carla M. Reyes", updatedInfo.fullName)
        assertEquals("09176667777", updatedInfo.mobileNumber)
        assertEquals(firstBarangay.id, updatedInfo.barangayId)
        assertEquals(firstBarangay.originLabel, updatedInfo.originBarangay)
        assertEquals(15.0, updatedInfo.commissionRate, 0.001)

        // Wrong current password & mismatched confirmation fail
        val wrongCurrent = authRepository.updateResellerPassword(
            resellerId = reseller.id,
            currentPassword = "wrongPassword",
            newPassword = "newPass456",
            confirmPassword = "newPass456"
        )
        assertTrue(wrongCurrent is AuthResult.Error)

        val mismatchConfirm = authRepository.updateResellerPassword(
            resellerId = reseller.id,
            currentPassword = "oldPass123",
            newPassword = "newPass456",
            confirmPassword = "differentPass"
        )
        assertTrue(mismatchConfirm is AuthResult.Error)

        // Valid password update switches login password
        val updatedPassword = authRepository.updateResellerPassword(
            resellerId = reseller.id,
            currentPassword = "oldPass123",
            newPassword = "newPass456",
            confirmPassword = "newPass456"
        )
        assertTrue(updatedPassword is AuthResult.Success)

        assertTrue(authRepository.loginReseller("09176667777", "oldPass123") is AuthResult.Error)
        assertTrue(authRepository.loginReseller("09176667777", "newPass456") is AuthResult.Success)
    }

    @Test
    fun `admin can remove or delete a reseller from a barangay`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        val barangay = voucherRepository.allBarangaysFlow.first().first()
        val promo = voucherRepository.observeActivePromosForBarangay(barangay.id).first().first()
        val resellersBefore = voucherRepository.observeResellersForBarangay(barangay.id).first()
        val target = resellersBefore.first()

        // Create a pending order for target reseller
        val pendingOrder = (voucherRepository.submitOrder(
            resellerId = target.id,
            promoId = promo.id,
            quantity = 3,
            receiptImagePath = createSampleReceiptPath("receipt_remove_reseller.jpg")
        ) as AuthResult.Success).data

        val deleteResult = voucherRepository.deleteReseller(target.id)
        assertTrue(deleteResult is AuthResult.Success)

        val resellersAfter = voucherRepository.observeResellersForBarangay(barangay.id).first()
        assertFalse(resellersAfter.any { it.id == target.id })

        // Pending order for deleted reseller is removed, while historical approved orders stay for barangay reports
        assertEquals(null, database.voucherOrderDao().getOrderById(pendingOrder.id))
        val barangayApproved = voucherRepository.observeOrdersForBarangay(barangay.id).first()
            .filter { it.resellerId == target.id && it.status == VoucherOrderEntity.STATUS_APPROVED }
        assertTrue(barangayApproved.isNotEmpty())
    }

    @Test
    fun `reseller multi-item batch order submits combined summary pushes per-profile vouchers and aggregates monthly report`() = runTest {
        voucherRepository.ensureDefaultsSeeded()

        val barangay = voucherRepository.allBarangaysFlow.first().first()
        val promos = voucherRepository.observeActivePromosForBarangay(barangay.id).first()
        val promo10 = promos.firstOrNull { it.price == 10.0 } ?: promos[0]
        val promo20 = promos.firstOrNull { it.price == 20.0 } ?: promos[1]

        val activationCode = (authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 10.0,
            barangayId = barangay.id,
            originBarangay = barangay.originLabel
        ) as AuthResult.Success).data.first().code
        val batchReseller = (authRepository.registerReseller(
            fullName = "Marco Polo",
            mobileNumber = "09178889900",
            password = "secret123",
            activationCode = activationCode
        ) as AuthResult.Success).data

        val receiptPath = createSampleReceiptPath("receipt_batch_combo.png")

        // Empty cart must fail
        val emptyCart = voucherRepository.submitBatchOrder(
            resellerId = batchReseller.id,
            items = listOf(CartItemRequest(promo10.id, 0), CartItemRequest(promo20.id, 0)),
            receiptImagePath = receiptPath
        )
        assertTrue(emptyCart is AuthResult.Error)

        // Multi-item cart submission (10x promo10 + 10x promo20) with single receipt
        val submittedBatch = (voucherRepository.submitBatchOrder(
            resellerId = batchReseller.id,
            items = listOf(
                CartItemRequest(promo10.id, 10),
                CartItemRequest(promo20.id, 10)
            ),
            receiptImagePath = receiptPath
        ) as AuthResult.Success).data

        assertEquals(VoucherOrderEntity.STATUS_PENDING, submittedBatch.status)
        assertEquals(20, submittedBatch.quantity)
        val expectedGross = (promo10.price * 10) + (promo20.price * 10)
        val expectedDiscount = VoucherRepository.roundCurrency(expectedGross * 0.10)
        val expectedNet = VoucherRepository.roundCurrency(expectedGross - expectedDiscount)
        assertEquals(expectedGross, submittedBatch.totalPrice, 0.01)
        assertEquals(expectedDiscount, submittedBatch.discountAmount, 0.01)
        assertEquals(expectedNet, submittedBatch.netAmountToPay, 0.01)
        assertTrue(submittedBatch.isMultiItemBatch())
        assertTrue(submittedBatch.itemizedSummaryText().contains("Total: 20 pcs"))

        // Approve order -> pushes 10 codes with promo10 profile and 10 codes with promo20 profile
        fakeMikrotikClient.createdUsers.clear()
        val approvedBatch = (voucherRepository.approveOrderAndGenerateTickets(submittedBatch.id) as AuthResult.Success).data
        assertEquals(VoucherOrderEntity.STATUS_APPROVED, approvedBatch.status)
        assertEquals(20, approvedBatch.codesList().distinct().size)
        assertEquals(20, fakeMikrotikClient.createdUsers.size)
        assertEquals(10, fakeMikrotikClient.createdUsers.count { it.profile == promo10.mikrotikProfile })
        assertEquals(10, fakeMikrotikClient.createdUsers.count { it.profile == promo20.mikrotikProfile })
        assertEquals(1, fakeMikrotikClient.createdUsers.map { it.comment }.distinct().size)

        // Mixed-price voucher stubs export properly
        val stubEntries = approvedBatch.stubEntries()
        assertEquals(20, stubEntries.size)
        assertEquals(10, stubEntries.count { it.unitPrice == promo10.price })
        assertEquals(10, stubEntries.count { it.unitPrice == promo20.price })

        val html = StorageHelper.formatPrintableHtml(approvedBatch)
        assertTrue(html.contains("PHP ${"%.2f".format(Locale.US, promo10.price)}"))
        assertTrue(html.contains("PHP ${"%.2f".format(Locale.US, promo20.price)}"))

        // Monthly report aggregates both promos cleanly
        val resellerOrders = voucherRepository.observeOrdersForReseller(batchReseller.id).first()
        val summary = VoucherRepository.computeMonthlySummary(resellerOrders, MonthYearKey.current())
        assertEquals(20, summary.ticketsBought)
        assertEquals(expectedGross, summary.grossSales, 0.01)
        assertEquals(expectedDiscount, summary.resellerCommission, 0.01)
        assertEquals(2, summary.promoBreakdown.size)
        val firstBreakdown = summary.promoBreakdown.first { it.unitPrice == promo10.price }
        val secondBreakdown = summary.promoBreakdown.first { it.unitPrice == promo20.price }
        assertEquals(10, firstBreakdown.ticketsCount)
        assertEquals(10, secondBreakdown.ticketsCount)
    }

    @Test
    fun `printable voucher sheet exports 4-column pdf and png and thermal printer builds 58mm and 80mm escpos bytes`() = runTest {
        voucherRepository.ensureDefaultsSeeded()
        val context = ApplicationProvider.getApplicationContext<Context>()

        val barangay = voucherRepository.allBarangaysFlow.first().first()
        val promo = voucherRepository.observeActivePromosForBarangay(barangay.id).first().first()
        val activationCode = (authRepository.generateActivationCodes(
            count = 1,
            presetCommissionRate = 10.0,
            barangayId = barangay.id,
            originBarangay = barangay.originLabel
        ) as AuthResult.Success).data.first().code
        val reseller = (authRepository.registerReseller(
            fullName = "Print Reseller",
            mobileNumber = "09175551122",
            password = "pass1234",
            activationCode = activationCode
        ) as AuthResult.Success).data

        val submitted = (voucherRepository.submitBatchOrder(
            resellerId = reseller.id,
            items = listOf(CartItemRequest(promo.id, 6)),
            receiptImagePath = createSampleReceiptPath("receipt_print_test.png")
        ) as AuthResult.Success).data
        val approved = (voucherRepository.approveOrderAndGenerateTickets(submitted.id) as AuthResult.Success).data

        // 1. 4-Column Printable HTML, PDF, and PNG Grid Sheet
        val html = StorageHelper.formatPrintableHtml(approved)
        assertTrue(html.contains("repeat(4, 1fr)"))
        assertTrue(html.contains("Connect WiFi"))
        assertTrue(html.contains(barangay.originLabel))

        val pdfBytes = StorageHelper.buildPureKotlinVoucherPdfBytes(approved)
        val pdfText = String(pdfBytes, Charsets.ISO_8859_1)
        assertTrue(pdfText.startsWith("%PDF-1.4"))
        assertTrue(pdfText.contains("Connect WiFi -> Open browser"))
        assertTrue(pdfText.contains(approved.codesList().first()))

        val pdfExport = StorageHelper.exportVoucherSheet(
            context = context,
            order = approved,
            format = StorageHelper.SheetExportFormat.PDF
        ).getOrThrow()
        assertTrue(pdfExport.shareablePdfFile.exists())
        assertTrue(pdfExport.shareablePdfFile.length() > 100L)

        val pngExport = StorageHelper.exportVoucherSheet(
            context = context,
            order = approved,
            format = StorageHelper.SheetExportFormat.PNG
        ).getOrThrow()
        val pngFile = pngExport.shareablePngFile
        assertNotNull(pngFile)
        assertTrue(pngFile!!.exists())
        assertTrue(pngFile.length() > 500L)

        // 2. 58mm & 80mm ESC/POS Thermal Receipt Output
        val bytes58 = EscPosThermalPrinter.buildOrderThermalBytes(approved, ThermalPaperWidth.MM_58)
        assertEquals(0x1B.toByte(), bytes58[0])
        assertEquals(0x40.toByte(), bytes58[1])
        val text58 = String(bytes58, Charsets.US_ASCII)
        assertTrue(text58.contains("-".repeat(32)))
        assertTrue(text58.contains("VOUCHER CODE"))
        assertTrue(text58.contains(approved.codesList().first()))
        assertTrue(text58.contains("Connect WiFi -> Open browser"))

        val bytes80 = EscPosThermalPrinter.buildOrderThermalBytes(approved, ThermalPaperWidth.MM_80)
        val text80 = String(bytes80, Charsets.US_ASCII)
        assertTrue(text80.contains("-".repeat(48)))

        val testBytes = EscPosThermalPrinter.buildTestPrintBytes(
            paperWidth = ThermalPaperWidth.MM_58,
            hotspotHeader = barangay.hotspotHeaderName,
            printerName = "MPT-II"
        )
        val testText = String(testBytes, Charsets.US_ASCII)
        assertTrue(testText.contains("THERMAL PRINTER TEST"))
        assertTrue(testText.contains("TEST-8899"))
    }

    @Test
    fun `receipt image is downscaled to max 600px jpeg sample receipt works and malformed orders never throw`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Oversized 2400x3200 PNG receipt URI is downscaled to <= 600px wide & compressed
        val oversizedFile = File(context.cacheDir, "oversized_gallery_photo.png")
        val bigBitmap = android.graphics.Bitmap.createBitmap(2400, 3200, android.graphics.Bitmap.Config.ARGB_8888)
        oversizedFile.outputStream().use { out ->
            bigBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        bigBitmap.recycle()

        val compressedPath = StorageHelper.copyPickedImageToInternalStorage(
            context = context,
            sourceUri = android.net.Uri.fromFile(oversizedFile),
            subDirName = "receipts",
            fileNamePrefix = "receipt"
        ).getOrThrow()

        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(compressedPath, bounds)
        assertTrue(bounds.outWidth in 1..600)
        assertTrue(bounds.outHeight in 1..1200)

        // 2. Missing/revoked receipt file path resolves cleanly to null
        assertEquals(null, StorageHelper.safeExistingFile("/missing/revoked/receipt.jpg"))

        // 2b. Unreadable content:// URI and corrupt image file return Result.failure cleanly
        val unreadableUriResult = StorageHelper.copyPickedImageToInternalStorage(
            context = context,
            sourceUri = android.net.Uri.parse("content://com.example.missing/receipt/999"),
            subDirName = "receipts",
            fileNamePrefix = "receipt"
        )
        assertTrue(unreadableUriResult.isFailure)

        val missingFile = File(context.cacheDir, "missing_receipt_file.jpg")
        val missingFileResult = StorageHelper.copyPickedImageToInternalStorage(
            context = context,
            sourceUri = android.net.Uri.fromFile(missingFile),
            subDirName = "receipts",
            fileNamePrefix = "receipt"
        )
        assertTrue(missingFileResult.isFailure)

        // 3. Malformed JSON, negative quantity, NaN price, and missing receipt never crash parsing
        val corruptedOrder = VoucherOrderEntity(
            id = 99L,
            resellerId = 1L,
            resellerName = "Test",
            resellerMobileNumber = "09170000000",
            promoId = 1L,
            promoTitle = "",
            mikrotikProfile = "",
            unitPrice = Double.NaN,
            quantity = -3,
            redeemedCount = 5,
            totalPrice = Double.POSITIVE_INFINITY,
            commissionPercent = 10.0,
            discountAmount = -1.0,
            netAmountToPay = Double.NaN,
            gcashRefNumber = "",
            receiptImagePath = "/nonexistent/revoked_uri.jpg",
            status = VoucherOrderEntity.STATUS_APPROVED,
            generatedCodes = "CODE1\n\nCODE2",
            batchItemsJson = "{broken json [null, 123]"
        )

        assertEquals(0, corruptedOrder.safeRedeemedCount)
        assertEquals(0, corruptedOrder.remainingCount)
        assertEquals(2, corruptedOrder.codesList().size)
        assertEquals(1, corruptedOrder.lineItems().size)
        assertEquals(2, corruptedOrder.stubEntries().size)
        assertTrue(corruptedOrder.itemizedSummaryText().contains("Total: 0 pcs"))
        assertEquals(emptyList<com.example.data.local.entity.OrderLineItem>(), VoucherOrderEntity.decodeLineItems("[null, 42]"))
    }

    @Test
    fun `file export viewer fallbacks and bluetooth safety guards never throw on missing files or unavailable adapter`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Missing file open/share returns Result.failure gracefully without throwing
        val missingPdf = File(context.filesDir, "vouchers/does_not_exist.pdf")
        assertTrue(StorageHelper.openOrSharePdf(context, missingPdf).isFailure)
        assertTrue(StorageHelper.openOrSharePng(context, missingPdf).isFailure)

        // 2. Empty voucher batch returns Result.failure cleanly instead of crashing PDF/PNG writer
        val emptyOrder = VoucherOrderEntity(
            id = 200L,
            resellerId = 1L,
            resellerName = "Test Reseller",
            resellerMobileNumber = "09170001111",
            promoId = 1L,
            promoTitle = "₱10 - 1 Hour",
            mikrotikProfile = "1hr",
            unitPrice = 10.0,
            quantity = 0,
            totalPrice = 0.0,
            commissionPercent = 10.0,
            discountAmount = 0.0,
            netAmountToPay = 0.0,
            gcashRefNumber = "",
            receiptImagePath = null,
            status = VoucherOrderEntity.STATUS_APPROVED,
            generatedCodes = ""
        )
        assertTrue(StorageHelper.exportVoucherSheet(context, emptyOrder, StorageHelper.SheetExportFormat.PDF).isFailure)
        assertEquals(emptyList<String>(), EscPosThermalPrinter.formatThermalPreviewLines(emptyOrder, ThermalPaperWidth.MM_58))

        // 3. Bluetooth helper methods never crash when adapter/permissions are unavailable
        val paired = EscPosThermalPrinter.getPairedPrinters(context)
        assertTrue(paired.isEmpty())
        var discoveryFinishedCalled = false
        val stopDiscovery = EscPosThermalPrinter.startDiscovery(
            context = context,
            onDeviceFound = {},
            onDiscoveryFinished = { discoveryFinishedCalled = true }
        )
        stopDiscovery()
        assertTrue(discoveryFinishedCalled)

        val printResult = EscPosThermalPrinter.sendBytesToPrinter(
            context = context,
            deviceAddress = "00:11:22:33:44:55",
            bytes = byteArrayOf(0x1B, 0x40)
        )
        assertTrue(printResult.isFailure)
    }

    @Test
    fun `mikrotik client routes 8728 and voucher creation through backend relay and classifies errors`() = runTest {
        // 1. Relay base URL resolver supports MIKROTIK_RELAY_BASE_URL, falls back to VITE_MIKROTIK_RELAY_BASE_URL, and trims trailing slash
        assertEquals(
            "https://relay.example.com",
            OkHttpMikrotikClient.resolveRelayBaseUrl(
                primary = "https://relay.example.com///",
                viteFallback = "https://fallback.example.com/"
            )
        )
        assertEquals(
            "https://fallback.example.com",
            OkHttpMikrotikClient.resolveRelayBaseUrl(
                primary = "YOUR_MIKROTIK_RELAY_BASE_URL",
                viteFallback = "https://fallback.example.com/"
            )
        )
        assertEquals(
            "",
            OkHttpMikrotikClient.resolveRelayBaseUrl(primary = "", viteFallback = "   ")
        )

        // 2. Without relay configured, 8728 must NOT open direct TCP socket and must return clear error mentioning MIKROTIK_RELAY_BASE_URL in Secrets
        val noRelayClient = OkHttpMikrotikClient(relayBaseUrl = "", relayApiKey = "")
        val directBlocked = noRelayClient.testConnectionWithMode(
            routerHostPort = "10.66.0.3:8728",
            username = "voucher_hex",
            password = "secret",
            apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
        )
        assertTrue(directBlocked is MikrotikResult.Error)
        val blockedMsg = (directBlocked as MikrotikResult.Error).message
        assertTrue(blockedMsg.contains("MIKROTIK_RELAY_BASE_URL", ignoreCase = true))
        assertTrue(blockedMsg.contains("Secrets", ignoreCase = true))

        // 3. Local test HTTP relay server verifying /test-connection, /generate-voucher, Node.js payload fields, auth header, and error classification
        val receivedPaths = mutableListOf<String>()
        val receivedAuth = mutableListOf<String?>()
        val receivedBodies = mutableListOf<String>()
        var nextStatusCode = 200
        var nextResponseBody = """{"ok":true,"boardName":"hEX S","version":"7.16","platform":"MikroTik"}"""

        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            receivedPaths.add(exchange.requestURI.path)
            receivedAuth.add(exchange.requestHeaders.getFirst("Authorization"))
            receivedBodies.add(exchange.requestBody.bufferedReader(Charsets.UTF_8).readText())
            val bytes = nextResponseBody.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(nextStatusCode, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/"
            val relayClient = OkHttpMikrotikClient(relayBaseUrl = baseUrl, relayApiKey = "test-relay-token")

            // Success Test Connection (masaga 10.66.0.3:8728 routed via /test-connection)
            val testOk = relayClient.testConnectionWithMode(
                routerHostPort = "10.66.0.3:8728",
                username = "voucher_hex",
                password = "pw1",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
            )
            assertTrue(testOk is MikrotikResult.Success)
            val info = (testOk as MikrotikResult.Success).data
            assertEquals("hEX S", info.boardName)
            assertEquals("7.16", info.version)
            assertEquals(OkHttpMikrotikClient.RELAY_TEST_PATH, receivedPaths.last())
            assertEquals("Bearer test-relay-token", receivedAuth.last())
            val testPayload = org.json.JSONObject(receivedBodies.last())
            assertEquals("10.66.0.3", testPayload.getString("host"))
            assertEquals(8728, testPayload.getInt("port"))
            assertEquals("voucher_hex", testPayload.getString("username"))
            assertEquals("voucher_hex", testPayload.getString("user"))
            assertEquals(BarangayEntity.API_MODE_ROUTEROS_8728, testPayload.getString("apiMode"))

            // Success voucher creation via /generate-voucher
            nextResponseBody = """{"ok":true}"""
            val createOk = relayClient.createHotspotVoucherUserWithMode(
                routerHostPort = "10.66.0.3:8728",
                username = "voucher_hex",
                password = "pw1",
                server = "hotspot1",
                profile = "1hr-10php",
                voucherCode = "AB12CD",
                comment = "vc-10",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
            )
            assertTrue(createOk is MikrotikResult.Success)
            assertEquals(OkHttpMikrotikClient.RELAY_CREATE_USER_PATH, receivedPaths.last())
            val createPayload = org.json.JSONObject(receivedBodies.last())
            assertEquals("10.66.0.3", createPayload.getString("host"))
            assertEquals(8728, createPayload.getInt("port"))
            assertEquals("voucher_hex", createPayload.getString("username"))
            assertEquals("voucher_hex", createPayload.getString("user"))
            assertEquals("AB12CD", createPayload.getString("code"))
            assertEquals("AB12CD", createPayload.getString("voucherPassword"))
            assertEquals("1hr-10php", createPayload.getString("profile"))
            assertEquals("hotspot1", createPayload.getString("server"))
            assertEquals("vc-10", createPayload.getString("comment"))

            // Auth error (401)
            nextStatusCode = 401
            nextResponseBody = """{"error":"Invalid credentials"}"""
            val authErr = relayClient.testConnectionWithMode(
                routerHostPort = "10.66.0.3:8728",
                username = "bad",
                password = "bad",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
            )
            assertTrue(authErr is MikrotikResult.Error)
            assertTrue((authErr as MikrotikResult.Error).message.contains("Authentication error", ignoreCase = true))

            // Timeout error (504)
            nextStatusCode = 504
            nextResponseBody = """{"error":"Gateway timeout"}"""
            val timeoutErr = relayClient.testConnectionWithMode(
                routerHostPort = "tunnel2.mozitechsvc.com:53760",
                username = "voucher_hex",
                password = "pw1",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
            )
            assertTrue(timeoutErr is MikrotikResult.Error)
            assertTrue((timeoutErr as MikrotikResult.Error).message.contains("timeout", ignoreCase = true))

            // Network/CORS error (502)
            nextStatusCode = 502
            nextResponseBody = """{"error":"Tunnel unreachable"}"""
            val netErr = relayClient.testConnectionWithMode(
                routerHostPort = "tunnel2.mozitechsvc.com:53760",
                username = "voucher_hex",
                password = "pw1",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
            )
            assertTrue(netErr is MikrotikResult.Error)
            assertTrue((netErr as MikrotikResult.Error).message.contains("Network/CORS error", ignoreCase = true))

            // Error classification for IOExceptions
            assertTrue(
                OkHttpMikrotikClient.classifyNetworkError(
                    java.net.SocketTimeoutException("timed out"),
                    "tunnel2.mozitechsvc.com:53760",
                    viaRelay = true
                ).contains("timeout", ignoreCase = true)
            )
            assertTrue(
                OkHttpMikrotikClient.classifyNetworkError(
                    java.net.UnknownHostException("no host"),
                    "tunnel2.mozitechsvc.com:53760",
                    viaRelay = true
                ).contains("Network", ignoreCase = true)
            )
        } finally {
            server.stop(0)
        }
    }
}
