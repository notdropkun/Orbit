## What changed

<!-- One or two sentences. -->

## Why

<!-- The problem this solves. Link the issue if there is one. -->

## Devices affected

- [ ] Watch (`wearApp`)
- [ ] Phone (`phoneApp`)
- [ ] Android TV (`tvApp`)
- [ ] Windows PC (`pcApp`)
- [ ] Shared code (`shared`)
- [ ] Docs only

## Checks

<!-- Paste the exact commands you ran and their results. -->

- Android unit tests:
- Android release builds:
- Windows tests / build:

## Hardware verification

<!-- Unit tests are not hardware proof. Say what you tested on a real device and what is still unverified. -->

- [ ] Hardware tested (say which devices and what you tested)
- [ ] Not tested on hardware — still unverified

## Checklist

- [ ] No secrets, keys, tokens, logs or `local.properties` added
- [ ] App ID stays `com.pieceofsheit.watchremote` (phone app still has 0 `INTERNET`)
- [ ] One-way control and watch-action allowlist unchanged
- [ ] Tests added or updated for changed logic
- [ ] Docs updated where behavior changed
