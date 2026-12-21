package com.example.jobsheetbook.ui.theme

import androidx.compose.ui.graphics.Color

// ── Grey & Deep Orange Reference Palette ──
val GreyDarkPrimary = Color(0xFF616161)  // Light primary (buttons/outlines), Dark top bar
val GreyPrimary = Color(0xFF9E9E9E)      // Light top bar / primaryContainer, Dark primary
val GreyLightPrimary = Color(0xFFF3F3F3) // Light background / neutral backdrop
val DeepOrangeAccent = Color(0xFFFF5722) // Accent (FAB, active highlights, active status)
val DividerGrey = Color(0xFFBDBDBD)      // Light mode dividers & outlines

// ── Premium Dark Palette (OLED Black) ──
val DeepNavy = Color(0xFF000000)      // Theme.kt (OLED black background), EntryFormScreen.kt, JobPreviewScreen.kt (dark-mode check)
val RichNavy = Color(0xFF121212)      // Dark elevated surface token
val SlateBlue = Color(0xFF333333)     // Theme.kt (dark mode outline / border)

// ── Accent: Neutral Grey / Deep Orange ──
val ElectricTeal = Color(0xFFFF5722)  // Deep Orange accent alias
val SoftTeal = Color(0xFF9E9E9E)      // Dark primary alias
val DeepTeal = Color(0xFF616161)      // Light primary / dark primaryContainer alias

// ── Accent: Deep Orange ──
val WarmAmber = Color(0xFFE64A19)     // Deep Orange 700
val SoftAmber = Color(0xFFFF5722)     // Deep Orange 500

// ── Status Colors ──
val StatusReceived = Color(0xFF787878)         // StatusUtil.kt, DashboardScreen.kt (Received: neutral charcoal-grey)
val StatusDiagnosing = Color(0xFFF59E0B)       // StatusUtil.kt, DashboardScreen.kt (Chip-Level / Sent out: amber)
val StatusWaiting = Color(0xFFEF4444)          // StatusUtil.kt, JobPreviewScreen.kt (Pending / On hold: red)
val StatusReady = Color(0xFF10B981)            // StatusUtil.kt, DashboardScreen.kt, SettingsScreen.kt (Ready: green)
val StatusDelivered = Color(0xFF10B981)        // StatusUtil.kt (Delivered: green)
val StatusReturned = Color(0xFF9E9E9E)         // StatusUtil.kt (Return: neutral grey)
val StatusAwaitingDelivery = Color(0xFFFF8A65) // StatusUtil.kt (Returned awaiting delivery: warm deep orange)

// ── Semantic Typography High-Contrast Tokens ──
val JobIdSemanticLight = Color(0xFFE64A19) // Theme.kt (Job ID text, light mode - Deep Orange 700)
val JobIdSemanticDark = Color(0xFFFF7043)  // Theme.kt (Job ID text, dark mode - Deep Orange 400)

val CustomerNameSemanticLight = Color(0xFF0F172A) // Theme.kt (Customer name text, light mode - deep slate ink)
val CustomerNameSemanticDark = Color(0xFFFEF3C7)  // Theme.kt (Customer name text, dark mode - warm ivory)

val BrandSemanticLight = Color(0xFF0369A1) // Theme.kt (Brand/device text, light mode - technical sky-blue)
val BrandSemanticDark = Color(0xFF38BDF8)  // Theme.kt (Brand/device text, dark mode - crisp sky-cyan)

val PhoneSemanticLight = Color(0xFF15803D) // Theme.kt (Phone number & call icon, light mode - forest green)
val PhoneSemanticDark = Color(0xFF4ADE80)  // Theme.kt (Phone number & call icon, dark mode - emerald green)

val TechMechIdSemanticLight = Color(0xFFD84315) // Theme.kt (TechMech ID text, light mode - Deep Orange 800)
val TechMechIdSemanticDark = Color(0xFFFF8A65)  // Theme.kt (TechMech ID text, dark mode - Deep Orange 300)

// Date & Time: Neutral Grey (secondary info)
val DateTimeLight = Color(0xFF757575) // EntryFormScreen.kt, JobPreviewScreen.kt (light mode timestamps)
val DateTimeDark = Color(0xFF9E9E9E)  // EntryFormScreen.kt, JobPreviewScreen.kt (dark mode timestamps)

// Uniform soft steel-blue for JobPreview section headers & created metadata
val SectionHeaderLite = Color(0xFF5B8EC4)

// ── Surface Palette ──
val SurfaceDark = Color(0xFF121212)         // Theme.kt (dark mode elevated cards, sheets, bottom nav on OLED black)
val SurfaceCard = Color(0xFF1C1C1C)         // Theme.kt (dark mode surfaceVariant / inset containers)
val SurfaceCardElevated = Color(0xFF262626) // Theme.kt (dark mode subtle borders / outlineVariant)
val SurfaceLight = Color(0xFFF3F3F3)        // Theme.kt (light mode screen background)
val SurfaceLightCard = Color(0xFFFFFFFF)    // Theme.kt (light mode cards, sheets, bottom nav)

// ── Neutrals ──
val TextPrimary = Color(0xFFFFFFFF)   // Theme.kt (dark mode primary text)
val TextSecondary = Color(0xFFB0B0B0) // Theme.kt (dark mode secondary text)
val TextMuted = Color(0xFF757575)     // Unused muted text token
val TextOnDark = Color(0xFFFFFFFF)    // Unused text-on-dark token

// ── Light Mode Text ──
val TextPrimaryLight = Color(0xFF212121)   // Theme.kt (light mode primary text)
val TextSecondaryLight = Color(0xFF757575) // Theme.kt (light mode secondary text)

// ── Dashboard & Accent Tokens ──
val DashboardBlue = Color(0xFFFF5722)           // Legacy alias mapped to Deep Orange (#FF5722)
val StatusInProgressBlue = Color(0xFFFF5722)    // StatusUtil.kt, DashboardScreen.kt (In Progress: Deep Orange)
val StatusReceivedLightBlue = Color(0xFF787878) // Unused Received stat widget accent token
val DashboardCardBg = Color(0xFF1A1A1A)         // Unused job card background token
val SearchBarBg = Color(0xFF1A1A1A)             // Unused search bar background token
val BottomNavBg = Color(0xFF1A1A1A)             // Unused bottom nav background token
val ChipOutline = Color(0xFF2E2E2E)             // Unused filter chip border token

// ── Error / Danger ──
val ErrorRed = Color(0xFFDC2626)               // SettingsScreen.kt (danger/error actions)
val ErrorRedContainer = Color(0xFF7F1D1D)      // Theme.kt (dark mode errorContainer)
val ErrorRedContainerLight = Color(0xFFFEE2E2) // Theme.kt (light mode errorContainer)
val VibrantRed = Color(0xFFFF5252)             // Theme.kt (dark mode error)
val RubyRed = Color(0xFFE0115F)                // Delete icons (JobPreviewScreen, RateBookScreen, TrashBinScreen, SettingsScreen)
