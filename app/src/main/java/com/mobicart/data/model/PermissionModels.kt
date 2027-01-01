package com.mobicart.data.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class PermissionAction(val label: String) {
    VIEW("View"),
    CREATE("Create"),
    EDIT("Edit"),
    DELETE("Delete"),
    APPROVE("Approve"),
    EXPORT("Export")
}

enum class AppModuleKey(val key: String, val displayName: String) {
    DASHBOARD_ANALYTICS("dashboard_analytics", "Dashboard & Analytics"),
    BUY_PHONE("buy_phone", "Buy Mobile"),
    SELL_PHONE("sell_phone", "Sell Mobile"),
    DEALER_BUY("dealer_buy", "Dealer Buy"),
    DUES_MANAGEMENT("dues_management", "Dues Management"),
    PARTIAL_DUE_PAYMENTS("partial_due_payments", "Partial Due Payments"),
    KYC_REGISTER("kyc_register", "KYC Register"),
    SHARE_STOCK("share_stock", "Share Stock"),
    INVENTORY_MANAGEMENT("inventory_management", "Inventory Management"),
    TRANSACTION_HISTORY("transaction_history", "Transaction History"),
    NOTIFICATIONS_FOLLOWUPS("notifications_followups", "Notifications & Follow-ups"),
    BUY_BACK_GUESS("buy_back_guess", "Guess Buyback"),
    PHONE_CHECK("phone_check", "Phone Check"),
    REPAIR_DESK("repair_desk", "Service Desk"),
    CASH_REGISTER("cash_register", "Cash & Wallet"),
    GST_COMPLIANCE("gst_compliance", "GST Compliance"),
    AUDIT_TRAIL("audit_trail", "Audit Trail")
}

enum class CalendarPermissionAction(val key: String, val label: String) {
    VIEW_CALENDAR("view_calendar", "View Calendar & Reminders"),
    CREATE_REMINDER("create_reminder", "Create Follow-ups & Reminders"),
    EDIT_RESCHEDULE("edit_reschedule", "Edit / Reschedule Date & Time"),
    COMPLETE_APPROVE("complete_approve", "Complete / Approve Follow-ups"),
    DELETE_REMINDER("delete_reminder", "Delete Reminders"),
    CUSTOM_TXN_DATE("custom_txn_date", "Select Custom Purchase / Sale / Due Dates")
}

enum class FinancialFieldPermission(val label: String) {
    PURCHASE_AMOUNT("Purchase Amounts"),
    SELLING_PRICE("Selling Prices"),
    PROFIT_MARGIN("Profit & Margins"),
    OUTSTANDING_DUES("Outstanding Dues")
}

@IgnoreExtraProperties
data class ModulePermissionSet(
    var view: Boolean = false,
    var create: Boolean = false,
    var edit: Boolean = false,
    var delete: Boolean = false,
    var approve: Boolean = false,
    var export: Boolean = false
) {
    fun allows(action: PermissionAction): Boolean = when (action) {
        PermissionAction.VIEW -> view
        PermissionAction.CREATE -> create
        PermissionAction.EDIT -> edit
        PermissionAction.DELETE -> delete
        PermissionAction.APPROVE -> approve
        PermissionAction.EXPORT -> export
    }

    fun withAction(action: PermissionAction, enabled: Boolean): ModulePermissionSet = when (action) {
        PermissionAction.VIEW -> copy(view = enabled)
        PermissionAction.CREATE -> copy(create = enabled)
        PermissionAction.EDIT -> copy(edit = enabled)
        PermissionAction.DELETE -> copy(delete = enabled)
        PermissionAction.APPROVE -> copy(approve = enabled)
        PermissionAction.EXPORT -> copy(export = enabled)
    }

    companion object {
        fun full() = ModulePermissionSet(view = true, create = true, edit = true, delete = true, approve = true, export = true)
        fun viewCreateEditApprove() = ModulePermissionSet(view = true, create = true, edit = true, delete = false, approve = true, export = true)
        fun viewOnly() = ModulePermissionSet(view = true)
        fun viewAndCreate() = ModulePermissionSet(view = true, create = true)
    }
}

@IgnoreExtraProperties
data class CalendarPermissions(
    var viewCalendar: Boolean = false,
    var createReminder: Boolean = false,
    var editReschedule: Boolean = false,
    var completeApprove: Boolean = false,
    var deleteReminder: Boolean = false,
    var selectCustomTransactionDates: Boolean = false
) {
    fun allows(action: CalendarPermissionAction): Boolean = when (action) {
        CalendarPermissionAction.VIEW_CALENDAR -> viewCalendar
        CalendarPermissionAction.CREATE_REMINDER -> createReminder
        CalendarPermissionAction.EDIT_RESCHEDULE -> editReschedule
        CalendarPermissionAction.COMPLETE_APPROVE -> completeApprove
        CalendarPermissionAction.DELETE_REMINDER -> deleteReminder
        CalendarPermissionAction.CUSTOM_TXN_DATE -> selectCustomTransactionDates
    }

    fun withAction(action: CalendarPermissionAction, enabled: Boolean): CalendarPermissions = when (action) {
        CalendarPermissionAction.VIEW_CALENDAR -> copy(viewCalendar = enabled)
        CalendarPermissionAction.CREATE_REMINDER -> copy(createReminder = enabled)
        CalendarPermissionAction.EDIT_RESCHEDULE -> copy(editReschedule = enabled)
        CalendarPermissionAction.COMPLETE_APPROVE -> copy(completeApprove = enabled)
        CalendarPermissionAction.DELETE_REMINDER -> copy(deleteReminder = enabled)
        CalendarPermissionAction.CUSTOM_TXN_DATE -> copy(selectCustomTransactionDates = enabled)
    }

    companion object {
        fun full() = CalendarPermissions(
            viewCalendar = true,
            createReminder = true,
            editReschedule = true,
            completeApprove = true,
            deleteReminder = true,
            selectCustomTransactionDates = true
        )
    }
}

@IgnoreExtraProperties
data class RoleDefinition(
    @DocumentId var id: String = "",
    var name: String = "",
    var description: String = "",
    var isSystemRole: Boolean = false,
    var branchRestriction: String = "ASSIGNED_BRANCH_ONLY", // "ALL_BRANCHES" or "ASSIGNED_BRANCH_ONLY"
    var storeRestriction: String = "ASSIGNED_STORE_ONLY", // "ALL_STORES" or "ASSIGNED_STORE_ONLY"
    var canViewPurchaseAmounts: Boolean = false,
    var canViewSellingPrices: Boolean = true,
    var canViewProfitMargins: Boolean = false,
    var canViewOutstandingDues: Boolean = false,
    var modulePermissions: Map<String, ModulePermissionSet> = emptyMap(),
    var calendarPermissions: CalendarPermissions = CalendarPermissions()
) {
    fun hasModulePermission(module: AppModuleKey, action: PermissionAction): Boolean {
        return modulePermissions[module.key]?.allows(action) ?: false
    }

    fun allowsFinancial(field: FinancialFieldPermission): Boolean = when (field) {
        FinancialFieldPermission.PURCHASE_AMOUNT -> canViewPurchaseAmounts
        FinancialFieldPermission.SELLING_PRICE -> canViewSellingPrices
        FinancialFieldPermission.PROFIT_MARGIN -> canViewProfitMargins
        FinancialFieldPermission.OUTSTANDING_DUES -> canViewOutstandingDues
    }

    fun allowsAllBranches(): Boolean = branchRestriction == "ALL_BRANCHES"
}

object DefaultRoles {
    fun allModulesFull(): Map<String, ModulePermissionSet> =
        AppModuleKey.entries.associate { it.key to ModulePermissionSet.full() }

    val superAdmin = RoleDefinition(
        id = "role-super-admin",
        name = UserRole.SUPER_ADMIN,
        description = "Unrestricted multi-branch & multi-store super administrator",
        isSystemRole = true,
        branchRestriction = "ALL_BRANCHES",
        storeRestriction = "ALL_STORES",
        canViewPurchaseAmounts = true,
        canViewSellingPrices = true,
        canViewProfitMargins = true,
        canViewOutstandingDues = true,
        modulePermissions = allModulesFull(),
        calendarPermissions = CalendarPermissions.full()
    )

    val owner = RoleDefinition(
        id = "role-owner",
        name = UserRole.OWNER,
        description = "Store Owner with full control across branches",
        isSystemRole = true,
        branchRestriction = "ALL_BRANCHES",
        storeRestriction = "ALL_STORES",
        canViewPurchaseAmounts = true,
        canViewSellingPrices = true,
        canViewProfitMargins = true,
        canViewOutstandingDues = true,
        modulePermissions = allModulesFull(),
        calendarPermissions = CalendarPermissions.full()
    )

    val admin = RoleDefinition(
        id = "role-admin",
        name = UserRole.ADMIN,
        description = "Branch Manager / Operations Lead (Selling & Dues ON; Purchase, Profit, Delete & Backdating OFF)",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ALL_STORES",
        canViewPurchaseAmounts = false,
        canViewSellingPrices = true,
        canViewProfitMargins = false,
        canViewOutstandingDues = true,
        modulePermissions = AppModuleKey.entries.associate {
            it.key to ModulePermissionSet.viewCreateEditApprove()
        },
        calendarPermissions = CalendarPermissions(
            viewCalendar = true,
            createReminder = true,
            editReschedule = true,
            completeApprove = true,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val staff = RoleDefinition(
        id = "role-staff",
        name = UserRole.FLOOR_STAFF,
        description = "Floor Sales & Intake Associate (Intake, Stock, KYC & Follow-ups; Dues/Txns View-only)",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ASSIGNED_STORE_ONLY",
        canViewPurchaseAmounts = false,
        canViewSellingPrices = true,
        canViewProfitMargins = false,
        canViewOutstandingDues = true,
        modulePermissions = mapOf(
            AppModuleKey.DASHBOARD_ANALYTICS.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.BUY_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.SELL_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.KYC_REGISTER.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.SHARE_STOCK.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.INVENTORY_MANAGEMENT.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.NOTIFICATIONS_FOLLOWUPS.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.BUY_BACK_GUESS.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.PHONE_CHECK.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.DUES_MANAGEMENT.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.TRANSACTION_HISTORY.key to ModulePermissionSet.viewOnly()
        ),
        calendarPermissions = CalendarPermissions(
            viewCalendar = true,
            createReminder = true,
            editReschedule = false,
            completeApprove = true,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val cashier = RoleDefinition(
        id = "role-cashier",
        name = UserRole.CASHIER,
        description = "Billing & Counter Collections (Partial Due Payments & KYC Create; Dues/Txns View-only)",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ASSIGNED_STORE_ONLY",
        canViewPurchaseAmounts = false,
        canViewSellingPrices = true,
        canViewProfitMargins = false,
        canViewOutstandingDues = true,
        modulePermissions = mapOf(
            AppModuleKey.DASHBOARD_ANALYTICS.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.PARTIAL_DUE_PAYMENTS.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.KYC_REGISTER.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.DUES_MANAGEMENT.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.TRANSACTION_HISTORY.key to ModulePermissionSet.viewOnly()
        ),
        calendarPermissions = CalendarPermissions(
            viewCalendar = true,
            createReminder = false,
            editReschedule = false,
            completeApprove = false,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val seller = RoleDefinition(
        id = "role-seller",
        name = UserRole.STAFF,
        description = "Store Seller restricted to Buy Phone, Sell Phone, and Inventory Viewing",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ASSIGNED_STORE_ONLY",
        canViewPurchaseAmounts = false,
        canViewSellingPrices = true,
        canViewProfitMargins = false,
        canViewOutstandingDues = false,
        modulePermissions = mapOf(
            AppModuleKey.DASHBOARD_ANALYTICS.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.BUY_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.SELL_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.INVENTORY_MANAGEMENT.key to ModulePermissionSet.viewOnly()
        ),
        calendarPermissions = CalendarPermissions(
            viewCalendar = false,
            createReminder = false,
            editReschedule = false,
            completeApprove = false,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val branchManager = RoleDefinition(
        id = "role-branch-manager",
        name = UserRole.BRANCH_MANAGER,
        description = "Branch Manager (Assigned branch operations, inventory, service desk & cash/wallet)",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ASSIGNED_STORE_ONLY",
        canViewPurchaseAmounts = true,
        canViewSellingPrices = true,
        canViewProfitMargins = true,
        canViewOutstandingDues = true,
        modulePermissions = AppModuleKey.entries
            .filter { it != AppModuleKey.AUDIT_TRAIL }
            .associate { it.key to ModulePermissionSet.viewCreateEditApprove() },
        calendarPermissions = CalendarPermissions(
            viewCalendar = true,
            createReminder = true,
            editReschedule = true,
            completeApprove = true,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val salesPerson = RoleDefinition(
        id = "role-sales-person",
        name = UserRole.SALES_PERSON,
        description = "Sales Person (Assigned branch buy/sell, stock search, service tickets & own txns)",
        isSystemRole = true,
        branchRestriction = "ASSIGNED_BRANCH_ONLY",
        storeRestriction = "ASSIGNED_STORE_ONLY",
        canViewPurchaseAmounts = false,
        canViewSellingPrices = true,
        canViewProfitMargins = false,
        canViewOutstandingDues = false,
        modulePermissions = mapOf(
            AppModuleKey.DASHBOARD_ANALYTICS.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.BUY_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.SELL_PHONE.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.INVENTORY_MANAGEMENT.key to ModulePermissionSet.viewOnly(),
            AppModuleKey.REPAIR_DESK.key to ModulePermissionSet.viewAndCreate(),
            AppModuleKey.CASH_REGISTER.key to ModulePermissionSet.viewAndCreate()
        ),
        calendarPermissions = CalendarPermissions(
            viewCalendar = true,
            createReminder = true,
            editReschedule = false,
            completeApprove = false,
            deleteReminder = false,
            selectCustomTransactionDates = false
        )
    )

    val builtInList = listOf(superAdmin, branchManager, salesPerson, owner, admin, staff, cashier, seller)

    fun resolveRoleForUser(user: StaffUser?, roles: List<RoleDefinition>): RoleDefinition {
        val pool = if (roles.isNotEmpty()) roles else builtInList
        if (user == null) return seller
        if (user.roleId.isNotBlank()) {
            pool.firstOrNull { it.id == user.roleId }?.let { return it }
        }
        return pool.firstOrNull { it.name.equals(user.role, ignoreCase = true) }
            ?: builtInList.firstOrNull { it.name.equals(user.role, ignoreCase = true) }
            ?: seller
    }
}
