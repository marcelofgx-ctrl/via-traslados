# APK rotation — verified dependency snapshot, 2026-12-11

Status: **BLOCKED FOR RETIREMENT — read-only evidence, not a deletion authorization.**

## Observed state
- Live publication 1.4.5: run 48779692780, success; verified fourteen private packages, twenty public legacy packages in its manifest.
- Read-only catalog audit 48780349466: active 4176 (1.4.4); founder candidates 4178/4179.
- Founder pilot validation 48781652392 and live check 48781848641 succeeded. These are historical evidence, not a fresh per-device inventory.
- Signed 1.4.6/4180 and recovery 4181: run 48790681901, all six jobs successful, not published. Original artifact 16524917794.
- Verified encrypted backup 16526978233, run 48794041889, expires 2027-01-10.
- No 1.4.6 publication run observed in latest Actions list.

## Target generations
Keep ordinary APKs 4176, 4178, 4180 and transition recoveries 4179, 4181. While 4176 is active, conservatively protect 4177 as well until its recovery obligation is explicitly superseded. A rollback's higher versionCode affects which later APK can install over it. Never reuse codes.

## Existing verified encrypted backups
These ZIP byte sizes are GitHub artifact metadata, not APK payload sizes, nor an invoice estimate.

| Generation | Artifact ID (30-day copy) | Bytes | Proposed action |
|---|---:|---:|---|
| 1.3.9 | 16522130500 | 273961172 | HOLD: legacy dependency |
| 1.4.0 | 16521831433 | 273971412 | HOLD: legacy dependency |
| 1.4.1 | 16521388842 | 273991892 | HOLD: legacy dependency |
| 1.4.2 | 16522225353 | 273991892 | HOLD: legacy dependency |
| 1.4.3 | 16521222198 | 274002132 | HOLD: legacy dependency |
| 1.4.4 | 16520142714 | 274032852 | KEEP |
| 1.4.5 | 16520602009 | 274114772 | KEEP |
| 1.4.6 | 16526978233 | 274176212 | KEEP |

Older five restored archives total 1,369,918,500 bytes; three retained restored archives total 822,323,836 bytes. All these backups are time-limited. Original duplicate archives, unsigned build artifacts, and public legacy packages are separate inventory categories and not included in these totals.

## Dependency blocker
The existing 1.4.5 publisher explicitly retrieves seven historical signing-run artifacts and requires exactly twenty public and fourteen private entries. The copy in via-apk-retention-readonly-20261211 uses restored copies instead, still seven historical pairs. Deleting old pairs first would make either implementation fail. The production publication write was previously denied by the tool's security controls. Do not circumvent that denial.

## Exit conditions
1. Obtain a fresh authorized read-only catalog, including active, installed, offered, pending, recovery, pinned and referenced version codes, and actual origin manifest. Do not infer device state from old evidence.
2. Integrate a reviewed version-independent publication procedure through the authorized production release process; no historical package-count assertions or obsolete workflow artifact dependencies.
3. Publish and verify the already signed 4180/4181 pair, preserve active 4176 and confirm founder-only authenticated offer. Verify exact hashes and recovery.
4. Apply apk-rotation-plan.cjs to complete verified inventory. Review all exceptions. Keep the prior origin deployment recoverable during transition.
5. Retire only reviewed unneeded live packages and verify all protected downloads and catalog references again. Separate retirement of live origin packages from deletion of encrypted archives; do not delete a required archive or historical metadata.
6. Preserve source commits, version codes, signed hashes, audit trails, and any artifact needed for a verified recovery. Retire obsolete workflow dependencies explicitly before expiration/deletion.

No production change, deletion, new signature, public APK URL or general distribution change was performed by this audit.
