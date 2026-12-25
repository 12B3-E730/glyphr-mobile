# Security Policy

## Reporting a Vulnerability

Please do not open a public issue for security vulnerabilities.

Instead, report suspected vulnerabilities privately via **GitHub Security Advisories** for this repository (`https://github.com/12B3-E730/glyphr-mobile/security/advisories/new`).

Include as much detail as possible:
- Affected version or commit
- Steps or sample file (`.gs2`, `.ttf`, `.otf`, `.woff`, or DSL/raw `.fea` input) to reproduce
- Expected vs. actual behavior and potential impact

Reports involving untrusted font binaries or `.gs2` imports parsed inside the isolated `androidx.javascriptengine` sandbox are especially appreciated.
