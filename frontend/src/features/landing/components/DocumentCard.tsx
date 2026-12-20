import type { SampleDocPage } from "../data/sampleDocs";

interface DocumentCardProps {
  doc: SampleDocPage;
}

function CardHeader({
  fileName,
  tag,
}: {
  fileName: string;
  tag: string;
}) {
  return (
    <div className="m-card-nav">
      <div className="m-doc-brand">
        <span
          className="inline-block rounded-full bg-current"
          style={{ width: "1.1cqw", height: "1.1cqw", opacity: 0.7 }}
        />
        <span>{fileName}</span>
      </div>
      <span className="m-doc-pill">{tag}</span>
    </div>
  );
}

export function DocumentCardContent({ doc }: DocumentCardProps) {
  switch (doc.id) {
    case "networks":
      return (
        <>
          <div className="m-card-bg" />
          <CardHeader fileName={doc.fileName} tag="TEXTBOOK · 142p" />
          <div className="stats">
            <div>
              <b>Ch. 4</b>
              <span>Transport Layer</span>
            </div>
            <div>
              <b>142p</b>
              <span>TCP &amp; Congestion</span>
            </div>
          </div>
          <div className="tag">
            Slow start, AIMD, fast recovery &amp; flow control mechanics.
          </div>
        </>
      );

    case "polaris":
      return (
        <>
          <div className="m-card-bg" />
          <CardHeader fileName={doc.fileName} tag="DESIGN DOC · MD" />
          <div className="big">v3.2</div>
          <div className="per">declarative reconciliation · system spec</div>
          <div className="plans">
            <div className="plan">
              <span>§3.1 State Diffing</span>
              <b>p.12</b>
            </div>
            <div className="plan">
              <span>§3.2 Lease Recovery</span>
              <b>p.19</b>
            </div>
            <div className="plan">
              <span>§3.4 Fenced Writes</span>
              <b>p.26</b>
            </div>
          </div>
          <div className="btn-chip">ws / docs-polaris</div>
        </>
      );

    case "paper":
      return (
        <>
          <div className="m-card-bg" />
          <CardHeader fileName={doc.fileName} tag="PAPER · 15p" />
          <div className="kicker">Research Paper · Vaswani et al.</div>
          <div className="ttl">
            Attention Is All You Need: scaled dot-product &amp; multi-head
            transformers
          </div>
          <div className="row">
            <div>
              <b>p.4</b>
              <span>Scaled dot-product</span>
            </div>
            <div>
              <b>p.5</b>
              <span>Multi-head attention</span>
            </div>
            <div>
              <b>p.6</b>
              <span>Positional encoding</span>
            </div>
          </div>
        </>
      );

    case "k8s":
      return (
        <>
          <CardHeader fileName={doc.fileName} tag="STUDY NOTES · 64p" />
          <div className="tiles">
            <div className="tile tile-a">
              <span
                className="font-mono uppercase opacity-65"
                style={{ fontSize: "1.2cqw", letterSpacing: "0.08em" }}
              >
                §5.1 · Probes
              </span>
              <svg viewBox="0 0 100 44" className="w-full h-auto opacity-85">
                <polyline
                  points="4,34 24,28 42,30 58,16 76,12 96,6"
                  fill="none"
                  stroke="#FF5A1F"
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <circle cx="96" cy="6" r="3" fill="#FF5A1F" />
              </svg>
            </div>
            <div className="tile tile-b">
              <span
                className="font-mono uppercase opacity-65"
                style={{ fontSize: "1.2cqw", letterSpacing: "0.08em" }}
              >
                §5.4 · HPA
              </span>
              <div
                className="font-sans font-light tracking-tight"
                style={{ fontSize: "3.9cqw", lineHeight: 1 }}
              >
                2→8<span style={{ fontSize: "1.5cqw", opacity: 0.7 }}> pods</span>
              </div>
            </div>
            <p>
              Kubernetes for SWE:{" "}
              <em>deployments, readiness probes &amp; graceful shutdown.</em>
            </p>
          </div>
          <div className="foot">
            <span>ws / platform-notes</span>
            <span>64 pages · markdown</span>
          </div>
        </>
      );

    case "java":
      return (
        <>
          <div className="m-card-bg" />
          <CardHeader fileName={doc.fileName} tag="INTERVIEW · MD" />
          <h3>
            Java 21
            <em>concurrency notes.</em>
          </h3>
          <div className="list">
            <div>
              <span>§2.1 Virtual Threads</span>
              <span>Pinning</span>
            </div>
            <div>
              <span>§2.3 ReentrantLock</span>
              <span>Carrier</span>
            </div>
            <div>
              <span>§4.0 ZGC &amp; G1GC</span>
              <span>Tuning</span>
            </div>
          </div>
        </>
      );

    case "kafka":
      return (
        <>
          <CardHeader fileName={doc.fileName} tag="HANDBOOK · 184p" />
          <div className="ttl">
            Kafka Handbook
            <br />
            <em>production field notes</em>
          </div>
          <div className="posts">
            <div className="post">
              <div
                className="thumb"
                style={{
                  background:
                    "linear-gradient(145deg, #d7dfe9 0%, #c1cde0 100%)",
                }}
              >
                <span
                  className="font-mono text-[#1e3150]"
                  style={{ fontSize: "1.25cqw" }}
                >
                  p.42 · OUTBOX
                </span>
              </div>
              <small>Reliability</small>
              <span>Transactional outbox &amp; relay</span>
            </div>
            <div className="post">
              <div
                className="thumb"
                style={{
                  background:
                    "linear-gradient(145deg, #f3dfd3 0%, #e8c3ad 100%)",
                }}
              >
                <span
                  className="font-mono text-[#69270c]"
                  style={{ fontSize: "1.25cqw" }}
                >
                  p.58 · DLQ
                </span>
              </div>
              <small>Retries</small>
              <span>Non-blocking retry &amp; DLT</span>
            </div>
            <div className="post">
              <div
                className="thumb"
                style={{
                  background:
                    "linear-gradient(145deg, #dce4dc 0%, #c1d1c2 100%)",
                }}
              >
                <span
                  className="font-mono text-[#1f3c24]"
                  style={{ fontSize: "1.25cqw" }}
                >
                  p.91 · KEYS
                </span>
              </div>
              <small>Ordering</small>
              <span>Partitioning by workspace</span>
            </div>
          </div>
        </>
      );
  }
}
