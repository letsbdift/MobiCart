# MobiCart — Second-Hand Mobile Purchase & Multi-Branch Store Management System

Android (Kotlin + Jetpack Compose + Material 3 + Dagger Hilt) application supporting offline **Demo** mode (`SQLite + Gson`) and live **Prod** mode (`Firebase Auth`, `Cloud Firestore` with offline persistence, `Firebase Storage`).

## Product Flavors
- `demo` (`com.mkcom.mobicart.demo`, `IS_DEMO = true`) — Pre-seeded multi-branch SQLite + Gson offline mode with Owner / Branch Admin / Staff role switcher.
- `prod` (`com.mkcom.mobicart`, `IS_DEMO = false`) — Live Firebase backend (`app/google-services.json`).

## Implemented Modules (1–20)
1. **Buy Phone (Customer Purchase)** — Customer + KYC capture, native `Bitmap` JPEG compression (~150–200 KB), payment modes & status.
2. **IMEI Barcode Scanner & Spec Auto-Fill** — CameraX + ML Kit on-device barcode scanner (`CODE_128`, `EAN_13`, `EAN_8`, `CODE_39`, `QR_CODE`) + 8-digit TAC auto-fill.
3. **Dealer Buy (Bulk B2B)** — Multi-IMEI batch intake, A/B/C grading, dealer ledger integration.
4. **Buyback Calculator** — Depreciation & functional deductions estimator + optional Gemini AI valuation.
5. **Phone Check (Device Diagnostics)** — 13-point hardware/functional checklist saved to device records.
6. **Ready to Sell Stock** — Cleared retail inventory filterable by brand/IMEI.
7. **Overall Stock View** — Status/Grade/Brand/Branch filters, repair cost editing, Inter-Branch Stock Transfer.
8. **Dealer Phone Grading** — A/B/C grading & refurbishment cost updates.
9. **Stock Audit** — Rapid IMEI scan vs branch inventory records.
10. **Share Ready Stock** — Native `PdfDocument` catalog & WhatsApp formatted text share (PIN-gated cost toggle).
11. **Sell Phone** — Net profit calculation, buyer billing, `PdfDocument` + `FileProvider` invoice export.
12. **SIM Sale** — Operator activations & commission tracking per branch.
13. **Sales History** — Searchable transaction log with invoice re-export.
14. **Dealers & Ledger** — Dealer profiles & Debit/Credit ledger.
15. **Dues Management** — Customer receivables & dealer payables with overdue indicators.
16. **Pending Items** — Repair/parts, missing accessories, incomplete KYC tracker.
17. **KYC Management** — Searchable ID proofs & document viewer linked to IMEI.
18. **Dashboard & Reports** — Today/Monthly KPIs, Compose `Canvas` 7-day Sales/Profit chart, branch comparison, PDF & CSV exports, Gemini Store Analytics.
19. **My Shop & Branches** — Business profile, GSTIN, branch management, transfer audit logs.
20. **Staff PIN Security** — 4-digit PIN gate (default `1234`) protecting profit margins, buy prices, ledger actions, and full exports.
