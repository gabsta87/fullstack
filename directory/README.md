# Directory — annotated phone directory

Separate service for the safety of advertisers: they rate the phone numbers of their clients
(1 to 5, reasons, optional comment) and look a number up before meeting someone.
Hosted on its own server, in another country than the Venus site.

## Privacy by design

- **No phone number travels or is stored.** The browser sends SHA-256 of the normalized number
  (E.164, e.g. `+41791234567`: lowercase hex, see `front/.../utils/directory.ts`); Venus forwards that hash; this service stores only an HMAC of it
  with its own secret (`DIRECTORY_HASH_KEY`). Without that key, the database cannot be matched
  against phone numbers. Never change the key once data exists.
- **No account identity.** Authors are pseudonyms computed by Venus (`authorRef`). Lookups never say
  who wrote a rating; moderation shows the pseudonym, which only Venus can map to an account.
- **No browser access.** Only the Venus backend calls the API, with `X-Directory-Key`
  (`DIRECTORY_API_KEY`, shared with Venus). Phone hashes are sent in bodies, never in URLs.
- Logs contain database ids only (no hashes, pseudonyms or comments).

## Rules

- One rating per author and number (rating again replaces it); the author can withdraw it.
- Positive: 4–5, neutral: 3, negative: 1–2 (`directory.negative-max-score`).
- Negative ratings of a number are shown **only from two of them** (different authors,
  `directory.min-negatives-shown`); below that they are neither shown nor counted.
- Reasons only on ratings of 3 or less; "other" needs a comment (max 1000 characters).
- Ratings hidden by an admin are neither shown nor counted; their author still sees them, marked hidden.
- 100 lookups per author per day (`directory.lookups-per-day`), against scraping.
- Access rules (who may rate or look up, how often) are enforced by Venus, which knows the accounts.

## API (`/api/v1`, header `X-Directory-Key`)

| Method | Path | Use |
|---|---|---|
| PUT | `/ratings` | rate a number `{phoneHash, authorRef, score, categories, comment}` |
| POST | `/ratings/remove` | withdraw one's rating `{phoneHash, authorRef}` |
| POST | `/lookup` | what is known about a number `{phoneHash, authorRef}` |
| GET | `/moderation/ratings?authorRef&entryId&hidden&page&size` | moderation list, newest first |
| POST | `/moderation/ratings/{id}/hide` · `/unhide` | hide `{reason}` / show again |
| DELETE | `/moderation/ratings/{id}` | delete |
| GET | `/health` | health check (no key) |

## Run

```bash
./gradlew test                                   # tests (H2 in memory)
cp .env.example .env                             # then fill in the secrets
docker compose --env-file .env up -d --build     # MySQL + service on port 8090
```
