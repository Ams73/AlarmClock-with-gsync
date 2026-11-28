# Firestore maps documents manually (no reflection-based toObject), so no model keep rules are needed.
# Credential Manager / Google ID
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
