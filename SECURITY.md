# Security Policy

Isola is a security library, so we treat vulnerabilities in it with priority.

## Reporting a vulnerability

**Please do not open a public issue for a security problem.**

Report it privately through GitHub: open the repository's **Security** tab and choose **Report a vulnerability**. This creates a private advisory that only the maintainers can see.

Please include:

- the affected version or commit
- what an attacker can do, and under which configuration
- steps or code to reproduce it, if you have them

## What to expect

- We aim to acknowledge reports within 7 days.
- We will keep you informed while we investigate and fix the issue.
- Once a fix is released, we publish an advisory and credit you, unless you prefer to stay anonymous.

## Supported versions

No version has been released yet. Once releases begin, the latest minor release will receive security fixes.

## Scope

In scope: ways to bypass detection that the documentation says Isola covers, ways to make Isola block legitimate traffic in shadow mode, crashes or resource exhaustion caused by crafted requests, and leaks of the data Isola stores.

Out of scope: attacks the documentation lists as non-goals, such as slow attackers who deliberately mimic normal users.
