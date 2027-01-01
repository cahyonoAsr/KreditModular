# BukuKredit Advanced Release R8 Optimization & Safe Keep Rules
# Full-Mode R8 optimization dengan shrinking, obfuscation, repacking & log stripping agresif
# namun tetap menjaga Firestore, MMKV, Coroutines, Credentials, Biometric & Compose 100% aman.

# 0. Advanced R8 Optimization Directives
-optimizationpasses 5
-allowaccessmodification
-mergeinterfacesaggressively
-repackageclasses 'o'
-renamesourcefileattribute SourceFile
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,SourceFile,LineNumberTable

# 0b. Pertahankan komponen AndroidManifest utama agar tidak pernah direpackage/diubah R8 Full Mode
-keep class com.bukukredit.bukukredit.BukuKreditApplication { *; }
-keep class com.bukukredit.bukukredit.MainActivity { *; }
-keep class com.bukukredit.bukukredit.service.DueReminderJobService { *; }
-keep class com.bukukredit.bukukredit.service.SuperUserNotificationJobService { *; }
-keep class com.bukukredit.bukukredit.service.BukuKreditFirebaseMessagingService { *; }
-keep class com.bukukredit.bukukredit.service.SuperUserBootReceiver { *; }
-keep class com.bukukredit.bukukredit.service.SuperUserNotificationActionReceiver { *; }

# 1. Pertahankan semua data model Firestore & serialisasi (@Keep, @DocumentId, @ServerTimestamp, @IgnoreExtraProperties)
-keep @androidx.annotation.Keep class * { *; }
-keep @com.google.firebase.firestore.IgnoreExtraProperties class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.PropertyName *;
    @com.google.firebase.firestore.ServerTimestamp *;
    @com.google.firebase.firestore.Exclude *;
}
-keep class com.bukukredit.bukukredit.data.model.** { *; }
-keep class com.bukukredit.bukukredit.data.preferences.** { *; }
-keepclassmembers enum com.bukukredit.bukukredit.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# 2. Firebase & Google Play Services (Firestore, Auth, Messaging, Remote Config, App Check, reCAPTCHA)
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.firebase.auth.** { *; }
-keep class com.google.firebase.firestore.** { *; }
-keep class com.google.firebase.remoteconfig.** { *; }
-keep class com.google.firebase.messaging.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.android.recaptcha.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
-dontwarn io.grpc.**

# 3. Kotlin Coroutines, Lifecycle, ProfileInstaller & Startup safety (R8 Full Mode)
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.android.AndroidDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keep class * implements androidx.startup.Initializer {
    public <init>();
}
-keep class androidx.profileinstaller.** { *; }
-keep class androidx.core.app.CoreComponentFactory { *; }

# 4. AndroidX Credentials, Biometric & Compose (penting untuk Google Sign-In in-app di build R8)
-keep class androidx.credentials.** { *; }
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class androidx.biometric.** { *; }
-keep class com.bukukredit.bukukredit.data.firebase.AuthManager { *; }

# 5. Pertahankan model pengaturan & serialisasi util/service untuk R8 full mode
-keep class com.bukukredit.bukukredit.util.MasterSecurityPreferences { *; }
-keep class com.bukukredit.bukukredit.service.AppSoundPreferences { *; }
-keep class com.bukukredit.bukukredit.service.SoundPackPreset { *; }
-keep class com.bukukredit.bukukredit.service.SoundClip { *; }
-keep class com.bukukredit.bukukredit.service.PrinterSettings { *; }
-keep class com.bukukredit.bukukredit.service.BackupBundle { *; }
-keep class com.bukukredit.bukukredit.service.SdCardBackupPreferences { *; }
-keep class com.bukukredit.bukukredit.service.PerformanceAiSettings { *; }
-keep class com.bukukredit.bukukredit.service.AiGuardianSettings { *; }
-keep class com.bukukredit.bukukredit.service.SecurityPostureReport { *; }
-keep class com.bukukredit.bukukredit.service.SduiRemoteConfigState { *; }

# 6. Strip verbose, debug & info Log calls in Release/R8 builds (simpan w/e untuk diagnostik error)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# 7. Tencent MMKV native JNI bridge (memory-mapped key-value storage)
-keep class com.tencent.mmkv.** { *; }
-dontwarn com.tencent.mmkv.**

# 8. Home Screen AppWidget receivers, RemoteViews services, and persisted widget models
-keep class com.bukukredit.bukukredit.widget.** { *; }

# 9. Multi-Project Firebase (BYOB), Secondary FirebaseApp, Play Services Identity Authorization & 3-Rule Auto-Provisioner
-keep class com.google.firebase.FirebaseApp { *; }
-keep class com.google.firebase.FirebaseOptions { *; }
-keep class com.google.firebase.FirebaseOptions$Builder { *; }
-keep class com.google.firebase.appcheck.debug.** { *; }
-keep class com.google.android.gms.auth.api.identity.** { *; }
-keep class com.google.android.gms.common.api.Scope { *; }
-keep class com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager { *; }
-keep class com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager$** { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner$** { *; }
-keep class com.bukukredit.bukukredit.data.firebase.GoogleServicesJsonParser { *; }
-keep class com.bukukredit.bukukredit.data.firebase.ParsedGoogleServicesResult { *; }

# 10. Advanced R8 Full Mode: Pool Auto-BYOB, Capacity, Diagnostics, Main DB Memory, Email Forwarder & Safe Kotlin Intrinsics Trimming
-keep class com.bukukredit.bukukredit.data.firebase.ByobPoolCapacityCalculator { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebasePlanTier { *; }
-keep class com.bukukredit.bukukredit.data.firebase.PoolServerAllocationStatus { *; }
-keep class com.bukukredit.bukukredit.data.firebase.PoolCapacityHealth { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseQuotaMetricBar { *; }
-keep class com.bukukredit.bukukredit.data.firebase.ByobPoolServerCapacitySnapshot { *; }
-keep class com.bukukredit.bukukredit.data.firebase.ByobPoolClusterSummary { *; }
-keep class com.bukukredit.bukukredit.data.firebase.ByobPoolSyncDiagnostics { *; }
-keep class com.bukukredit.bukukredit.data.firebase.DiagnosticSeverity { *; }
-keep class com.bukukredit.bukukredit.data.firebase.MainDatabaseMemoryAnalyzer { *; }
-keep class com.bukukredit.bukukredit.data.firebase.DatabaseMemoryCategory { *; }
-keep class com.bukukredit.bukukredit.data.firebase.CollectionMemoryEntry { *; }
-keep class com.bukukredit.bukukredit.data.firebase.OnDeviceStorageFootprint { *; }
-keep class com.bukukredit.bukukredit.data.firebase.MainDatabaseMemoryReport { *; }
-keep class com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator { *; }
-keep class com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator$** { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseProjectCleanupEngine { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseProjectCleanupEngine$** { *; }
-keep class com.bukukredit.bukukredit.data.firebase.TenantConnectionTestResult { *; }
-keep class com.bukukredit.bukukredit.data.firebase.PoolServerDiagnosticResult { *; }
-keep class com.bukukredit.bukukredit.data.firebase.WorkspaceAccessRepository$SuperUserDatabaseWipeSummary { *; }
-keep class com.bukukredit.bukukredit.data.firebase.FirebaseRealtimeSyncMonitor { *; }
-keep class com.bukukredit.bukukredit.data.firebase.SyncConnectionState { *; }
-keep class com.bukukredit.bukukredit.service.MasterEmailAlertForwarder { *; }
-keep class com.bukukredit.bukukredit.service.MasterEmailAlertForwarder$** { *; }
-keep class com.bukukredit.bukukredit.service.SuperUserNotificationStateStore { *; }
-keep class com.bukukredit.bukukredit.service.SuperUserNotificationStateStore$** { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridMediaStorageMode { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridDriveFolderCategory { *; }
-keep class com.bukukredit.bukukredit.data.local.PdfDriveStoreResult { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridMediaConfig { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridVaultStats { *; }
-keep class com.bukukredit.bukukredit.data.local.VaultZipTransferResult { *; }
-keep class com.bukukredit.bukukredit.data.local.DriveFlushReport { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridMediaVault { *; }
-keep class com.bukukredit.bukukredit.data.local.HybridMediaVault$** { *; }
-keep class com.bukukredit.bukukredit.data.local.LocalMediaOffloadStore { *; }
-keep class com.bukukredit.bukukredit.data.local.PaidOffContractArchiver { *; }
-keep class com.bukukredit.bukukredit.data.local.PaidOffContractArchiver$** { *; }
-keep class com.bukukredit.bukukredit.util.VectorSignatureCodec { *; }
-keep class com.bukukredit.bukukredit.util.VectorSignatureCodec$** { *; }
-keep class com.bukukredit.bukukredit.util.CustomerMediaUtils { *; }
-keep class com.bukukredit.bukukredit.util.CustomerMediaUtils$** { *; }
-keep class com.bukukredit.bukukredit.ui.theme.StudioCrystalBackdropState { *; }
-keep class com.bukukredit.bukukredit.ui.theme.SwipeEngineConfig { *; }

# Strip verbose Kotlin runtime parameter null-check strings in Release/R8 builds to reduce DEX size & leak surface
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
}

# R8 Full Mode compatibility guards for Kotlinx, OkHttp/Okio & Google APIs
-dontwarn kotlinx.coroutines.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn java.lang.invoke.StringConcatFactory

