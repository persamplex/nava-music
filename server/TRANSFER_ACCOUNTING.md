# Authorized transfer point accounting

This is a generic accounting-only API for verified, authorized transfers, not a music acquisition API. It does not fetch, stream, proxy, authorize source rights, or receive any media URLs or audio. Callers must verify authorization and successful completion in their own transfer component. Existing external retrieval is not wired into this API.

All three endpoints use the existing registered device identity headers. Submit JSON `{"transferId":"transfer-<unique UUID>"}`. Use the same ID for all requests and retries for a particular transfer.

| Method/route | Accounting effect |
|---|---|
| POST /v1/points/transfer/reserve | Holds one available point, no ledger debit |
| POST /v1/points/transfer/commit | After verified transfer success, writes one debit (-1) exactly once |
| POST /v1/points/transfer/release | Releases held point after cancel or failure, without debit |

Responses contain `ok`, `transferState` (reserved/committed/released/expired/not_reserved),
`balance` (available), `totalBalance` (actual ledger balance), `reservedBalance`,
`transferId`, `idempotent`, and `reservationExpiresAt` (epoch milliseconds).
Insufficient balance is HTTP 409 with `error: "insufficient_points"`. Other invalid
transitions are 409; the client must check both `ok` and `transferState`.
A successful repeated `reserve` does not authorize a second concurrent transfer
with the same ID; a caller must retain its local transfer lifecycle.
A repeated `commit` is idempotent. A released or expired transfer cannot be committed;
a committed transfer cannot be released. A release before a reservation creates a
tombstone preventing a delayed reservation from holding a coin. A reservation
expires after two hours to avoid permanently stranded spendable balance.

`Points.newTransferId`, `reserveTransfer`, `commitTransfer`, and
`releaseTransfer` are generic Android client wrappers. On null (transport failure),
retain the transfer ID and reconcile with the same operation. Treat an unknown
result of reserve as not allowing a transfer; release it if abandoning.
Do not report completion until the verified successful transfer has a confirmed commit.

Database migration is additive: `transfer_reservations` is created automatically.
Existing wheel reward schedule, claim identity, and ledger are preserved. Wheel and
points responses present spendable balance, including any active holds.

Run isolated tests (no credentials, no external audio): 
```
python3 -B server/test_transfer_accounting.py
```

Server deployment and public endpoint verification with a synthetic account are separate;
this branch does not modify a live database or connect media sources.
