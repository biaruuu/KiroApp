# Kiro account services, 1.0.74

The Android prerelease workflow does not deploy Firebase. Only select the Firebase project that owns the Android app com.biaruuu.kiro used by the release workflow. Never commit credentials. Use an authorized CLI login and Application Default Credentials for the migration. Functions require a billing-enabled project, Firestore Native mode and a service identity with access to the default database and Firebase Auth user deletion. Default region is us-central1.

## Before rollout

1. Compare the live rules with firestore.rules. Merge any unrelated production differences first. Export a backup of the default database. Check existing documents under users for unexpected branches and oversized image data. Confirm no other service uses the new collection names.
2. Review account deletion with the operator. This worker deletes private data, hosted rooms, identifiable activity in Firestore and the Auth account. It retains a minimal server-only UID tombstone and anonymous reason counts. It does not delete external service logs. Check event retry alerts and capacity, especially if there are many parties. Use a staging project for validation and do not invoke kiroDelete on a real account during verification.
3. In PowerShell from the production checkout, supply the verified project ID and deploy only this codebase. Use Node 22. Ensure npm dependencies and deploy tools are available.

```powershell
$env:GOOGLE_CLOUD_PROJECT = Read-Host "Kiro Firebase project ID"
npx -y firebase-tools@latest apps:list ANDROID --project $env:GOOGLE_CLOUD_PROJECT
npm --prefix functions install --ignore-scripts
npx -y firebase-tools@latest deploy --only firestore:rules --project $env:GOOGLE_CLOUD_PROJECT
npx -y firebase-tools@latest deploy --only functions:kiro-account --project $env:GOOGLE_CLOUD_PROJECT
npx -y firebase-tools@latest functions:list --project $env:GOOGLE_CLOUD_PROJECT
```

4. Verify kiroVote, kiroProfile, kiroDelete and kiroCleanup are active and confirm Firestore event delivery. Verify rule denials for client writes to totals, ledger and guards, cross-account private data, invalid votes and invalid viewer fields. With controlled test accounts, inspect an actual private vote and its server total. Exercise PIN verification and throttling. No composite indexes are needed. Check that the worker identity can read collection groups and run single-field queries.
5. With Application Default Credentials for the same project, run the following once. This operation reads all existing votes and server ledger entries. It uses the same idempotent transactions as kiroVote. It can be restarted after failure. The last step enables the Android account controls and public counter reads. Check function logs and compare private document counts with aggregates before promoting.

```powershell
node functions/migrate.js $env:GOOGLE_CLOUD_PROJECT
```

## Data boundaries

- The original library stays at users/{uid}/data/library. Other profiles use library_{profileId} under the same collection. Profile overrides live in users/{uid}/viewers/{profileId}. The original name and avatar are fallbacks. Existing username and decoration records remain intact.
- Each users/{uid}/episodeReactions/{animeId}_{absoluteEpisode} holds one up or down choice. An absent vote means neither. The worker reads current state and the private kiroLedger/{uid}/entries/{key} record in a transaction, then updates episodeTotals/{key}. Processing is eventual. Old clients can still vote.
- PIN verifiers and backoff live only in kiroLocks/{uid}/profiles/{id}. Owner-readable users/{uid}/guards/{id} contains rating, lock status and a revision. PIN and age gates protect navigation in this client. Household members share one Firebase identity. These controls cannot isolate a household member from a modified client, older client, or direct access with the account's credentials. Offline metadata and settings can be stale.
- A pending kiroDeletions/{uid} document is a write barrier and trigger for the retryable worker. Monitor outstanding jobs until done. Investigate persistent errors before retrying a failed event. The client signs out on acceptance. Do not mistake acceptance for completion.
- Discord is not configured. It requires a registered Discord application, redirect URI, OAuth state and token handling, supported activity integration, and separate opt-in before sharing. Google connection uses Firebase sign-in providers. No Discord credentials or simulated connection states are included.
