export interface SampleDocPage {
  id: "networks" | "polaris" | "paper" | "k8s" | "java" | "kafka";
  fileName: string;
  workspace: string;
  totalPages: number;
  citationCount: number;
  qaOutput: string;
  metaOutput: string;
}

export const SAMPLE_DOCS: SampleDocPage[] = [
  {
    id: "networks",
    fileName: "computer-networks-ch4.pdf",
    workspace: "cs-networks",
    totalPages: 142,
    citationCount: 2,
    qaOutput: `Q: Why does TCP halve cwnd on triple
   duplicate ACKs instead of resetting?

A: A triple dup-ACK signals mild packet
   loss while packets still flow, so
   Fast Recovery halves cwnd rather
   than dropping back to 1 MSS [1].

   Only a full timeout triggers Slow
   Start from cwnd = 1 [2].

[1] computer-networks-ch4.pdf · p.84
[2] computer-networks-ch4.pdf · p.87`,
    metaOutput: `// workspace: cs-networks
// sources: p.84, p.87
// grounded: 100% cited
// mode: hybrid search`,
  },
  {
    id: "polaris",
    fileName: "polaris-architecture-guide.md",
    workspace: "docs-polaris",
    totalPages: 48,
    citationCount: 2,
    qaOutput: `Q: How does Polaris recover an expired
   reconciliation lease safely?

A: ReconcileLeaseRecoveryWorker runs on
   a separate scheduler and reclaims
   stale leases with an atomic CAS
   version check [1].

   In-flight workers fail their fenced
   write instead of corrupting state [2].

[1] polaris-architecture-guide.md · §3.2
[2] polaris-architecture-guide.md · §3.4`,
    metaOutput: `// workspace: docs-polaris
// sources: §3.2, §3.4
// grounded: 100% cited
// cache: workspace v4`,
  },
  {
    id: "paper",
    fileName: "attention-is-all-you-need.pdf",
    workspace: "ai-papers",
    totalPages: 15,
    citationCount: 3,
    qaOutput: `Q: Why scale dot-product attention
   by 1 / sqrt(d_k)?

A: Large d_k pushes dot products into
   regions where softmax has vanishingly
   small gradients [1]. Scaling keeps
   unit variance across dimensions [2].

   Multi-head projection then attends
   to distinct subspaces in parallel [3].

[1] attention-is-all-you-need.pdf · p.4
[2] attention-is-all-you-need.pdf · p.4
[3] attention-is-all-you-need.pdf · p.5`,
    metaOutput: `// workspace: ai-papers
// sources: p.4, p.5
// grounded: 100% cited
// passages: 3 verified`,
  },
  {
    id: "k8s",
    fileName: "kubernetes-for-swe.md",
    workspace: "platform-notes",
    totalPages: 64,
    citationCount: 2,
    qaOutput: `Q: What happens when a readiness probe
   fails vs. a liveness probe?

A: A failed readiness probe removes the
   Pod IP from Service endpoints so no
   new traffic is routed to it [1].

   A failed liveness probe tells kubelet
   to restart the container [2].

[1] kubernetes-for-swe.md · §5.1
[2] kubernetes-for-swe.md · §5.2`,
    metaOutput: `// workspace: platform-notes
// sources: §5.1, §5.2
// grounded: 100% cited
// passages: 2 verified`,
  },
  {
    id: "java",
    fileName: "java-21-interview-notes.md",
    workspace: "java-21-prep",
    totalPages: 38,
    citationCount: 2,
    qaOutput: `Q: When can a Java 21 virtual thread
   still pin its carrier thread?

A: Virtual threads unmount on blocking
   I/O, except inside a synchronized
   block or a native JNI call [1].

   Replacing synchronized with
   ReentrantLock avoids pinning [2].

[1] java-21-interview-notes.md · §2.1
[2] java-21-interview-notes.md · §2.3`,
    metaOutput: `// workspace: java-21-prep
// sources: §2.1, §2.3
// grounded: 100% cited
// passages: 2 verified`,
  },
  {
    id: "kafka",
    fileName: "memora-kafka-handbook.pdf",
    workspace: "backend-infra",
    totalPages: 184,
    citationCount: 2,
    qaOutput: `Q: How do we prevent duplicate chunks
   when Kafka redelivers an event?

A: Write domain state and outbox rows
   in one Postgres transaction, then
   deduplicate by eventId on consume [1].

   Poison payloads move to the Dead
   Letter Topic after 3 retries [2].

[1] memora-kafka-handbook.pdf · p.42
[2] memora-kafka-handbook.pdf · p.58`,
    metaOutput: `// workspace: backend-infra
// sources: p.42, p.58
// grounded: 100% cited
// passages: 2 verified`,
  },
];
