# Security Policy

## Supported versions

Only the latest `main` branch is supported with security fixes.

## Report a vulnerability privately

Please do **not** open a public issue for security problems.

Use GitHub's private vulnerability reporting: go to the repository **Security** tab → **Report a vulnerability**. Include:

- which device and app is affected (watch, phone, TV, PC)
- what an attacker can do, and what access they need
- steps to reproduce, or a small proof of concept
- the version or commit you tested

Please keep reports private until a fix is released. Expect an initial reply within 7 days.

## In scope

- Pairing or authentication bypass between watch and PC, phone or TV
- Paths that let a PC, phone or TV act on the watch outside the approved watch-action allowlist
- TV LAN crypto issues (ECDH P-256, SAS, HMAC-SHA256 frames), LAN address checks
- Permission bypass, intent redirection or exported components in the Android apps
- Remote code execution, path traversal or unsafe file handling in file beam features
- Secret leakage: API keys, pairing tokens, logs or stored credentials

## Out of scope

- Attacks that need a rooted watch, phone or TV, or a debug build
- Attacks that need the attacker to already control your PC or local network
- Phishing, social engineering, or physical access to an unlocked device
- Denial of service by flooding a local network
- Reports about missing hardening headers on third-party sites

## Safe harbour

Good-faith research that follows this policy is welcome. Do not access data that is not yours, do not disrupt other people's devices, and give us time to fix the issue before you publish.
