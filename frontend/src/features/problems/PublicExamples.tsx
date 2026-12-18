import type { Example } from "../../lib/types";

export function PublicExamples({ examples }: { examples: Example[] }) {
  if (!examples.length) return <p>No public examples available.</p>;

  return examples.map((example, index) => (
    <div className="example-card" key={index}>
      <strong>Example {index + 1}</strong>
      <label>Input</label>
      <pre className="overflow-auto">{example.input || "(empty)"}</pre>
      <label>Expected output</label>
      <pre className="overflow-auto">{example.expectedOutput || "(empty)"}</pre>
      {example.explanation && (
        <p className="plain-content">{example.explanation}</p>
      )}
    </div>
  ));
}
