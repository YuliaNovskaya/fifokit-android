# FIFOKIT test status

Last record update: 2026-12-27 (Australia/Perth). This is the record-update date, not an inferred test-execution date.

Repository: `YuliaNovskaya/fifokit-android`.
Android branch: `phase-7`. iOS branch: `feature/kmp-ios`.

Use one combined register with separate platform results. Keep this file identical on both working branches when recording status updates; it is not two independent checklists.

## Rules for continuing work

- Read this file before proposing tests or changes.
- Keep Completed items closed. Reopen only a specific case for a relevant code/configuration change, an observed failure or an explicit user request. Record the reason and follow the user's approval requirements.
- Missing history means Unknown evidence, not automatically Open, Failed or untested. Clarify a specific uncertainty before requesting a repeat.
- Record the platform, scope, evidence and result. A test present in source code is not proof that it ran.
- An Open item identifies pending work; it does not authorize implementation changes. Follow the user's current approved scope.
- Preserve approved wording, fields, layout and colours during unrelated fixes. In particular, keep the approved `Shift gross` label and concise display unless the user requests a change.
- After a confirmed result, update the affected entry and synchronize this file across both branches. If copies diverge, reconcile their evidence without silently dropping completed results.

## Completed: automated calculator tests

Evidence: the user ran the commands on their Mac and reported `BUILD SUCCESSFUL` for each of the three runs below. These are user-reported passes, not CI results.

| Area | Android: completed | iOS: completed |
| --- | --- | --- |
| Advanced pay, including salary and configured-rate regressions | `PayCalculationEngineTest` | `PayCalculationEngineTest` |
| Roster-to-shift generation | `RosterPayShiftGeneratorTest` | `RosterPayShiftGeneratorTest` |
| Basic earnings calculations | `FinanceCalculatorTest` | `FinanceCalculatorTest` |
| Financial goals | Goal cases within `FinanceCalculatorTest` | `FinancialGoalCalculatorTest`, `WorkingWeekGoalTest` |

Recorded runs:

1. Android: `:app:testDebugUnitTest`, filtered to `com.fifokit.app.domain.finance.PayCalculationEngineTest` and `com.fifokit.app.domain.finance.RosterPayShiftGeneratorTest`.
2. Android: `:app:testDebugUnitTest`, filtered to `com.fifokit.app.domain.finance.FinanceCalculatorTest`.
3. iOS: the configured simulator test task (`:shared:iosSimulatorArm64Test` or `:shared:iosX64Test`, selected by the command for the Mac architecture), filtered to `com.fifokit.shared.finance.*`.

The first Android attempt stopped during compilation because `FinanceCalculatorTest.kt` lacked the `RosterCalculator` import. Commit `3cf3832` added that import; the user then reported successful runs. That compilation blocker is resolved.

Code references used for the test instructions:

- Android: `3cf383203abcc5e6fa372773da2bf30ba5787178`.
- iOS: `d70c397668201a900aae532e51d3935c24c9dc27`.

These identify the branch revisions used for the instructions. The user's exact local checkout SHA and full test reports were not captured. A recorded pass covers the named suites; it is not a claim that every app feature or every Android/iOS case is identical.

## Completed: manual checks and retained confirmations

| Check | Recorded result and scope |
| --- | --- |
| iOS Google sign-in and roster restoration | Completed. The user signed in with the same account used on Android and confirmed that their rosters were restored on iOS. |
| Backup/sync reliability | Completed, user-confirmed earlier in the workflow and carried forward after the user's reminder. Detailed per-step and per-platform results were not recovered. Keep this group closed. |
| Shared rosters | Completed, user-confirmed earlier in the workflow and carried forward after the user's reminder. Working invitation links and roster-name updates were explicitly reported. Detailed results for stopping sharing, removing a shared roster and invalid invitations were not recovered individually. Keep the completed sharing checks closed. |
| Full public-holiday shift at 100/hour for 12 hours | Completed. The user reported `1200 on both platforms`. This confirms that specific example. |
| Weekend shift example at 80/hour for 12 hours | Completed. The user reported `960`; separate platform results were not stated in that reply. |
| iOS local StoreKit product loading | Completed. After selecting the `FIFOKITStoreKitTesting` scheme in the simulator workflow, the user confirmed that Monthly and Annual prices appeared. |
| iOS local StoreKit monthly purchase and Pro activation | Completed. The user selected Monthly, confirmed Subscribe, reported the successful-purchase message with `Environment: Xcode`, and then confirmed that FIFOKIT Pro appeared active in the app. This records a local test transaction and initial app entitlement activation. |
| iOS local StoreKit Pro persistence after relaunch | Completed. In response to the stop/relaunch check using the same test scheme and simulator, the user confirmed that the app still showed Pro-active. |
| iOS local StoreKit annual purchase and Pro activation | Completed. After reporting that they subscribed to Annual, the user confirmed that the app showed Pro active. |
| iOS local StoreKit Restore purchases with no active subscription | Completed. After deleting test transactions in Xcode, the user tapped Restore purchases, accepted the simulated Apple Account authentication, and reported the message that no active FIFOKIT Pro subscription was found. The user had also reported Pro inactive after the reset. |
| iOS local StoreKit cancellation before purchase confirmation | Completed. In response to the Monthly purchase-popup cancellation check, the user confirmed that `Purchase cancelled` appeared and Pro stayed inactive. |
| iOS local StoreKit Restore purchases with an existing active subscription | Completed. After the direct Restore purchases test using the approved test-screen change, the user reported that Pro remained active and no error appeared. This records the button flow while an existing local subscription was already active. |

## Completed: agreed local iOS StoreKit checklist

Scope: the local Xcode simulator checks recorded above. App Store Connect sandbox and production validation remain outside these results.

### Local test setup

The user authorized the existing purchase-code review and local StoreKit test setup. The existing purchase and restore actions are retained.

Setup on `feature/kmp-ios`:

- `iosApp/FIFOKIT.storekit`: one subscription group with `com.fifokit.pro.monthly` (AUD1/month) and `com.fifokit.pro.annual` (AUD10/year). These are local test prices, not App Store pricing.
- `iosApp/iosApp.xcodeproj/xcshareddata/xcschemes/FIFOKITStoreKitTesting.xcscheme`: a shared Debug run scheme using that configuration and the `-FIFOKITStoreKitTesting` launch argument.
- `iosApp/iosApp/Info.plist`: `FIFOKITProProductIDs` contains the two matching product IDs.
- `iosApp/iosApp/RosterServices.swift`: the dedicated test run ignores saved debug Pro overrides and prevents the debug toggle from forcing Pro access. StoreKit entitlements determine Pro access in this mode.
- `iosApp/iosApp/RosterDestination.swift`: the user-approved test-screen change keeps the existing Restore purchases button visible while Pro is active in Debug runs carrying `-FIFOKITStoreKitTesting`. Other builds retain the existing Free-only visibility.

Verification: configuration/source consistency checked, including product IDs, subscription periods, scheme target and configuration reference, and Debug-only override handling. No Xcode build or purchase/restore execution was run by the assistant.

User execution evidence is recorded in the Completed table above. The instructions used iOS setup commit `e35de6ce9f1405823487889ea62acb5fe6f13137` and active-Pro restore-button setup commit `88155dbaf4e5176191d9ba60d44de19143ec231a`. The user's exact local checkout SHAs were not supplied.

The user clarified that their earlier cancellation meant deleting a test transaction in Xcode. This was a reset of the local simulated purchase history. The empty-history restore message is now confirmed and recorded as completed above.

The agreed local checklist is completed: product loading/prices, monthly purchase and Pro activation, annual purchase and Pro activation, Pro persistence after relaunch, Restore purchases with no active subscription, cancellation before purchase confirmation, and Restore purchases while an existing subscription is active.

The user approved exposing the existing Restore purchases button while Pro is active in the dedicated StoreKit test scheme. This setup change is implemented in `RosterDestination.swift`; source review confirmed that it uses the existing restore action. The assistant has not run an Xcode build or this new button-path check.

Latest user result: after the direct restore test, `Pro remains active and no error appears.` This closes the final open item in the agreed local StoreKit checklist. No repeated local check is pending in this register.

The earlier physical-iPhone build was blocked because the user's Personal Team does not support the Associated Domains entitlement. The test workflow then moved to the simulator.

Last user-reported setup: Personal Team; iOS subscription products had not been created in App Store Connect. This setup uses a local StoreKit configuration. App Store Connect sandbox and production purchase results are not established.

Android app code is not changed by this setup. Both branches carry this same status record.

## Current: requested polishing

Scope approved by the user: focused iOS polishing for widgets, welcome/account button alignment, FIFO calculator keyboard dismissal and the Pro page; inspect the review prompt and advanced-pay shift presentation. The user explicitly approved correcting Android widget colours as well.

Source reviewed: iOS `6c59fd4aa5edeab3af2da10df582619a1b5f2b20`; Android `2a36751a4233739948fefabfb50d116ff0b95e2d`. The implementation changes below are recorded in the commits containing this section.

| Item | Platform and change/review | Verification status |
| --- | --- | --- |
| Widget colours | Both platforms: WORK `#C4B5FD`, OFF `#F5A623`, DAY `#23AD23`, NIGHT `#3949AB`, public holidays `#F48FB1`. Black shift/holiday text except white NIGHT text. These match the current in-app calendars in both appearances. | Source mappings and widget call sites checked. Build and visual confirmation are pending. |
| Review prompt | iOS already has the custom prompt and App Store review request. Eligibility requires at least 3 days and 4 counted roster saves, with the existing 7-day shown/60-day dismissed cooldowns. Android has the same thresholds and cooldown lengths. | Existing source checked; no review-flow change. Runtime display was not tested by the assistant. |
| Welcome and account buttons | iOS: horizontally center Create roster/Sign in and the account content action buttons. | Source checked. Visual confirmation is pending. |
| FIFO calculator keyboard | iOS: the initial field Done buttons are superseded by the user-approved keyboard follow-up below. Basic and advanced pay forms dismiss on an empty-area tap or a user drag of the form. | Completed. After the update instructions and the request to check the gap and dismissal in Rates by day, the user reported `ok, all good now.` See the completed follow-up below. |
| Advanced-pay shift breakdown | Both implementations already select the current calendar palette and preserve the roster's WORK/DAY/NIGHT status. The public-holiday split and Shift gross calculation are already present. | Existing source and roster-to-shift mappings checked; no breakdown change. |
| FIFOKIT Pro presentation | iOS: group the existing feature list, center content, and use consistent full-width Monthly/Annual buttons. | Source checked. Visual confirmation is pending. Product lookup, purchase/restore handlers, entitlement checks and the dedicated StoreKit test hook are retained. |

Remaining visual checks in this polishing register concern widget colours in light/dark appearances, the centered iOS buttons and the Pro page. The keyboard follow-up is completed by the user confirmation below. The completed calculator, sign-in, backup, sharing and local StoreKit results above remain closed.

No Xcode/Gradle build or device/simulator execution was run by the assistant for this polishing change.

### Completed: keyboard spacing and dismissal

The user reported the remaining issue specifically in FIFO Pay Calculator → Advanced pay settings → Rates by day → Day/Night hourly rate. The supplied screenshot shows a large blank band between the bottom navigation and the numeric keypad. The earlier Done-button change only covered the basic FIFO rate/hours/allowance inputs; it did not establish a pass for the advanced screen.

The user asked for an alternative to an extra Done button, then approved inspecting/correcting the keyboard layout and removing the previously added field buttons. Current changes:

- `ContentView.swift`: ignore only the keyboard safe-area region in the outer SwiftUI wrapper so Compose handles keyboard avoidance. `IosAppShell.kt` and the Compose controller were inspected.
- `IosPayCalculatorScreen.kt`: remove the added Done-button helper and restore the original three numeric fields. Add dismissal on an unconsumed empty-area tap or a `DragInteraction.Start` from the form's scroll state.
- `AdvancedPaySettingsScreen.kt`: add the same tap/drag dismissal to the advanced form, including its day/night rate fields. This source change preserves its existing rate updates, validation and save handlers.
- The proposed Done button for the advanced numeric-field helper was never published; the approved interaction uses gestures.

Verification: source comparison confirms the basic field restoration matches its pre-Done source and that the added gesture handling leaves calculation/value-change code intact. The drag handler observes actual user-drag interactions rather than programmatic focus scrolling. SwiftUI keyboard avoidance is adjusted at the Compose host. No Xcode build or device/simulator run was performed by the assistant.

User confirmation: following the update instructions for iOS code commit `7675942e65fc7a1fbf5b2615bf62e728cc5c6da2` and the request to check the blank gap and tap/scroll dismissal in the same Rates by day field, the user replied `ok, all good now.` This closes the reported keyboard-spacing and dismissal issue as a user-reported pass. The exact local checkout SHA and individual field-by-field results were not supplied; no additional repeat is pending for this accepted follow-up. Existing calculator, sharing, backup and StoreKit passes remain completed.

## Unknown details: evidence gaps, not new tasks

- Individual steps and platform-specific outcomes within the earlier completed backup/sync and sharing checks.
- Exact local test commit IDs, execution dates, iOS simulator architecture and full test reports.
- Separate platform identification for the manual weekend result.
- Any other proposed test area without a recorded result or agreed scope.

Do not turn these evidence gaps into a generic retesting checklist or remove the completed status of the checks above.

## Recording a future result

Add or update only the relevant entry with: test/case, platform and branch, code revision when supplied, result, and the user's confirmation or execution evidence. For a reopened case, also record the specific change/failure and the agreed scope.
