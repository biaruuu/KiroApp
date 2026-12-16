# Kiro backend status and deployment for 1.0.75

This supersedes the initial 1.0.74 plan. The Kiro project is kiro-4428a. Billing is off. Do not enable billing, enable paid services, or deploy functions without owner approval.

## Atomic votes on the existing plan

firestore.rules was deployed and compared to the live release. The private vote collection remains authoritative. No user identifier is included in episodeTotals. Before migration, users can keep their legacy private votes. When kiroBackend/counters.mode is atomic, owner-only writes require a matching total delta in the same batch, validated from both sides with getAfter. Removing a vote records none. Concurrent writes from one account based on stale state are rejected and roll back to the authoritative snapshot. Old clients cannot vote after cutover, so update them before enabling the feature.

Production returned HTTP 429 during inventory. The migration stops before locking any documents on a failed preflight. After quota recovery, use PowerShell with the authorized Firebase CLI account and Node 22, from this checkout. Keep credentials outside the repository.

```powershell
npx -y firebase-tools@15.40.0 login:list
$cli = Get-ChildItem "$env:LOCALAPPDATA\npm-cache\_npx\*\node_modules\firebase-tools\package.json" | Where-Object { (Get-Content $_ -Raw | ConvertFrom-Json).version -eq "15.40.0" } | Select-Object -First 1
$env:NODE_PATH = $cli.Directory.Parent.FullName
node functions/migrate.js
```

Review available quota, check the inventory and ensure no old server aggregation trigger exists. If successful run `node functions/migrate.js --apply`. This takes a short write lock, inventories votes again and commits all totals and the atomic flag together. No votes are removed. Existing counters, malformed votes or more than 450 totals require operator review. A failed commit tries to restore legacy mode with a version precondition. If interrupted while migrating, inspect totals and the lock before recovery. Verify listener results on two signed-in clients before promoting. Never set the flag manually in place of a successful migration.

## Profile services

Default history stays in users/{uid}/data/library. Other profiles retain their own library_{profileId}. Viewer overrides store bounded JPEG artwork. A profile banner is limited to 405000 raw bytes, an avatar to 220000. Existing images stay readable. Same-account profiles are a family UI boundary, not distinct Firebase identities.

The separate kiroBackend/status.account flag must remain off until a trusted backend is available. Profile PINs, protected rating changes and deletion depend on these services. Do not publish that flag merely because voting is online. The optional Functions implementation uses Node 22 with Admin SDK credentials supplied by the environment. If separately approved, review live rules and IAM, secrets, backup, retention, billing and retry limits, then install dependencies in functions and deploy only functions:kiro-account. Verify kiroProfile and its throttling on staging. Review kiroDelete and kiroCleanup with the operator. Do not invoke account deletion during development or verification. User deletion includes the private library, votes, profile records, hosted rooms, associated Firestore posts and the Auth user. The retry worker retains an access-blocking tombstone. External service logs and the privacy policy need owner review.

No additional composite index is required for these operations. Contact messages use feedback with legacy createdAt milliseconds for ordering and a server timestamp in submittedAt. The administrator Letters tab reads both. No sample support tickets were sent.
