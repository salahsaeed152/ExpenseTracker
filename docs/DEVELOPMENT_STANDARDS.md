# ExpenseTracker Development Standards

These standards are the permanent engineering reference for all ExpenseTracker features, refactors, and reviews. Every new feature and screen modification must comply with the rules below.

---

## A. Architecture

- Follow the existing **MVVM + Clean Architecture** boundaries (`domain`, `data`, `presentation`).
- Keep all business logic, validation rules, and financial calculations out of Composables.
- Use `ViewModel` classes with `StateFlow` for presentation state and orchestration.
- Keep the `domain` layer pure Kotlin and independent of Android UI frameworks (`android.*`, Compose, Resources).
- Follow existing dependency injection (Hilt) and repository conventions.
- Prefer simple, direct solutions and reuse existing abstractions; avoid speculative or unnecessary abstraction layers.

---

## B. Localization

- Every new user-facing string (titles, labels, hints, buttons, dialogs, error messages, empty states, and accessibility descriptions) **must** be added to both:
  - `app/src/main/res/values/strings.xml` (English)
  - `app/src/main/res/values-ar/strings.xml` (Arabic)
- Never introduce hardcoded user-facing strings in Kotlin or Composable files.
- Resolve strings in Compose with `stringResource(...)` and counts with `pluralStringResource(...)`.
- Preserve 100% resource key parity and exact format placeholder signatures (position and type) between English and Arabic. `StringResourceParityTest` must stay green.
- Use all appropriate Arabic CLDR plural quantity forms (`zero`, `one`, `two`, `few`, `many`, `other`).
- Map enum values (e.g., `AccountType`, `TransactionFormType`) to explicit localized string resources via presentation mappers. Never display raw enum names (`enum.name`, `.lowercase()`, etc.) as UI labels.
- Preserve user-customized database content (such as renamed categories or accounts). Never overwrite existing database rows merely to localize their display.

---

## C. RTL and Bidirectional Text

- All screens and components must support both **Arabic (RTL)** and **English (LTR)** layouts.
- Use logical layout directions (`Start` / `End`, `Arrangement.Start` / `Arrangement.End`, `padding(start = ..., end = ...)`) instead of hardcoded `Left` / `Right`.
- Use auto-mirrored directional icons (`Icons.AutoMirrored.*`) or locale-appropriate resources for back arrows, forward indicators, and directional transfer flows.
- Handle mixed Arabic/English text and dynamic values safely:
  - Isolate dynamic account names, currency codes, amounts, and identifiers using `BidiFormatter.getInstance().unicodeWrap(...)` or Unicode directional isolates when interpolated into sentences or routes.
  - Verify signed amounts (`+`, `-`) and transfer arrows render in logical reading order in RTL.
- Use Western Arabic digits (`0–9`) for financial amounts, numeric inputs, and formatted balances unless an explicit product decision changes this standard.

---

## D. Design System

- Use the centralized theme foundation under `com.ward.expensetracker.ui.theme`:
  - `ExpenseTrackerTheme`
  - `MaterialTheme.colorScheme`
  - `MaterialTheme.typography` (complete 15-style Material 3 type scale in `Type.kt`)
  - `MaterialTheme.shapes` / `AppShapes` (`Shape.kt`)
  - `AppSpacing`, `AppSize`, `AppBorder`, `AppElevation` (`DesignTokens.kt`)
- Never hardcode `Color(0xFF...)` constants inside UI Composables or feature components. Always use `MaterialTheme.colorScheme` semantic roles (e.g., `background`, `surface`, `surfaceVariant`, `primary`, `primaryContainer`, `onSurface`, `onSurfaceVariant`, `outlineVariant`, `error`, `errorContainer`).
- Reuse `AppSpacing` (primarily 8dp grid: `4.dp`, `8.dp`, `12.dp`, `16.dp`, `24.dp`, `32.dp`) and `AppShapes` (standard card radius `16.dp` via `AppShapes.Card`).
- Reuse `AppBorder.Thin` (`1.dp`) for outlined cards and `AppBorder.Focused` (`1.5.dp`) for active/error input containers.
- Maintain a minimum **48dp × 48dp** interactive touch target (`AppSize.MinTouchTarget`) for every clickable control, icon button, chip, and stepper.
- Provide localized, meaningful `contentDescription` values for non-decorative icons, images, progress indicators, and action controls.
- Ensure every new or updated component supports both **light and dark themes** with readable contrast.

---

## E. Compose and State

- Keep Composables focused on rendering UI state and forwarding user events.
- Collect `StateFlow` using lifecycle-aware APIs (`collectAsStateWithLifecycle()`).
- Maintain strict unidirectional data flow (state down, events up).
- Avoid duplicated mutable state and unnecessary recompositions; derive computed UI values cleanly with `remember` / `derivedStateOf` when needed.
- Use immutable, stable UI state models and clear, well-named event callbacks.
- Respect edge-to-edge system bar insets (`WindowInsets.navigationBars`, `imePadding()`, `Scaffold` padding).
- Assign descriptive `snake_case` `testTag` modifiers to primary interactive controls and key test assertions.

---

## F. Testing

- Add JVM unit tests for domain logic, mappers, formatters, and ViewModels.
- Keep `StringResourceParityTest` passing on every change touching string resources.
- Add Compose UI tests when practical and supported by the existing project setup.
- Verify Arabic and English resource behavior and plural rules.
- Verify light and dark theme compatibility when modifying visual components.
- Never claim emulator or device instrumentation tests passed unless they were actually executed.

---

## G. Financial Integrity

- Keep all financial calculations strictly independent of device locale and display formatting.
- **Never** use `Double` or `Float` for financial arithmetic.
- Use the existing `Money` domain model and exact minor-unit integer conventions (and exact decimal/BigDecimal rate handling where already established).
- Format monetary values only at the presentation boundary (e.g., via `MoneyFormatter`).
- Preserve currency precision, rounding rules, and immutable ledger/opening-balance invariants.

---

## H. Future Feature Checklist

Review this checklist before marking any feature or UI change complete:

- [ ] Architecture boundaries (`domain` / `data` / `presentation`) respected.
- [ ] All user-facing strings added to both `values/strings.xml` and `values-ar/strings.xml`.
- [ ] No hardcoded strings or raw enum identifiers displayed in UI.
- [ ] RTL layout direction, bidirectional text isolation, and directional icons reviewed.
- [ ] Both light and dark themes supported with no hardcoded `Color(0xFF...)` values.
- [ ] Shared typography, `AppSpacing`, `AppShapes`, `AppSize`, and `AppBorder` tokens reused.
- [ ] Minimum 48dp touch targets and localized accessibility labels provided.
- [ ] Financial calculations remain locale-independent with exact minor-unit precision.
- [ ] Appropriate unit/parity tests added and executed; build and APK verified.
- [ ] No unrelated regressions or out-of-scope changes introduced.
