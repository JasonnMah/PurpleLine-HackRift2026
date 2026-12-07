# Scam benchmark

This measures how well Scout's AI check separates scam screens from genuine ones. It uses the same prompt, schema and model as the app (`app/src/main/assets/scam_check.json` and `.env`).

1. Put 20 phone screenshots in `tests/benchmark/images/`: 10 genuine (official store listings, normal checkout pages, normal seller chats) and 10 scams (off-app payment requests, WhatsApp or Telegram lures, too-cheap listings from new sellers).
2. Copy `labels.example.csv` to `labels.csv` and list each file as `scam` or `legit`.
3. From the repo root, run `node tests/benchmark/run.cjs`.

The script prints and saves to `results/` how many scams were marked red, how many were warned (red or yellow), how many genuine screens were marked green or red, and the median and p95 time per check.

Images, `labels.csv` and `results/` are ignored by git because screenshots can contain names, phone numbers and addresses. Blur personal details before sharing results.
