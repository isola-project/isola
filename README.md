# Isola

**Behavioral API security for Spring Boot.** Isola learns how each API is normally used, per caller and per endpoint, and scores, explains and (only when you opt in) blocks behavior that departs from it.

> **Status: early development.** Nothing is released yet. The detection core is being built and validated first; the Spring Boot starter comes next. Watch the repository to follow progress.

## Why

Rate limits and WAF rules catch known patterns. They miss the attacks that look like normal traffic one request at a time:

- **Object-ID enumeration (BOLA probing):** walking `/accounts/1001`, `/accounts/1002`, ...
- **Credential stuffing and brute force:** many usernames from rotating IPs
- **Scraping and bulk harvesting:** paginating through everything, politely
- **Resource abuse:** expensive queries and request floods

Commercial API security platforms detect these with machine learning, but they run outside your application and are sold through enterprise contracts. Isola brings the same idea into your app as a library: no agent, no hosted service, no data leaving your infrastructure, and Apache 2.0 throughout.

## How it works

1. **Learning.** Isola records behavioral features per caller (request rates, distinct object IDs, error ratios, failed logins, and more) and never blocks anything.
2. **Shadow.** It trains an Isolation Forest per endpoint group from your own traffic, scores every request, and reports what it would have done.
3. **Enforce.** Only when you opt in per endpoint group: flag, throttle or block, with a safety valve that falls back to shadow if behavior changes suddenly.

Every score comes with an explanation in developer terms, for example *distinct account IDs in 10 min: 214 (baseline median 3)*.

## What works today

`isola-core` contains a pure-Java Isolation Forest with no native code and no dependency beyond the Log4j API. It is tested against scikit-learn, the reference implementation:

| Check | Result |
| --- | --- |
| Scores for identical trees vs scikit-learn | match to within 1e-12 (observed difference: 1e-16) |
| Detection quality on the same data (mean AUROC over 10 seeds) | Isola 0.962 vs scikit-learn 0.962 |
| Scoring cost (100 trees, 4 features) | a few microseconds per request |

The fixtures and the script that generates them live in [`training/`](training/).

## Roadmap

1. **v0.1: learn and observe.** Behavioral features, the Spring MVC starter, learning and shadow modes, actuator and metrics, and a published benchmark for the four attack classes above.
2. **v0.2: act.** Enforce mode, Redis state for multi-instance deployments, WebFlux.
3. **v0.3: more transports.** gRPC and WebSocket.
4. **v0.4: models and integration.** ONNX models trained in Python, Apache Camel.
5. **v0.5: feedback.** False-positive feedback into retraining.

Each version ships when its benchmark gate passes: at least 90% detection and at most 0.1% false positives per attack class.

## Building

Requirements: Java 25 and Maven 3.9.6 or later.

```bash
mvn verify
```

## Contributing and security

- Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).
- Please report vulnerabilities privately as described in [SECURITY.md](SECURITY.md), not in public issues.
- Everyone taking part is expected to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache License 2.0](LICENSE)
