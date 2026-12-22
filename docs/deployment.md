# Phase 8 deployment plan

Deployment follows the Phase 7 security and integration checks. The milestones below describe the planned release. No cloud resources are deployed by this document.

## 8.1 Release preparation

- Confirm the target Firebase project, billing and environment configuration with the project owner.
- Review test results, sensitive data access, retention and deletion decisions. Document unresolved risks and the release decision.
- Prepare trusted platform-admin provisioning and recovery procedures. Keep credentials and signing keys out of Git.

## 8.2 Firebase deployment

- Verify Authentication providers and authorized domains for the target project.
- Deploy the reviewed Firestore Security Rules and indexes to the approved project.
- Evaluate App Check for supported clients and verify enforcement before enabling it.
- Confirm admin access and denied access for unauthorized users with controlled test accounts.

## 8.3 React portal hosting

- Build the production portal with the approved Firebase configuration.
- Configure Firebase Hosting for the portal, including the single-page app route fallback.
- Verify HTTPS, sign-in and platform-admin workflows at the hosted URL.

## 8.4 Android release

- Build and sign the release APK or Android App Bundle using the approved release key.
- Verify the release connects to the intended Firebase project and includes the required offline model assets.
- Distribute through the approved channel and check installation, public SOS and rescue mode on a physical phone.

## 8.5 Release verification and recovery

- Run controlled end-to-end checks using clearly fictional reports and test accounts.
- Confirm monitoring, costs and access controls. Record release versions and results.
- Document rollback steps for Hosting and rules, Android release recovery, and who can perform them.
