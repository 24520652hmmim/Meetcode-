import { lazy, Suspense, useState } from "react";
import { Button, Select } from "antd";
import { Link, useParams } from "react-router-dom";
import { env } from "../../lib/env";
import {
  ComingSoon,
  DemoNotice,
  DifficultyTag,
  LoadingCard,
  PageHeading,
} from "../../components/Common";
import { languageOptions } from "../../lib/presentation";
import { demoRecommendations, demoTemplates } from "../../mocks/future";
import type { Language } from "../../lib/types";
const CodeEditor = lazy(() => import("../../components/CodeEditor"));
export function DemoWorkspacePage() {
  const { id } = useParams();
  const [language, setLanguage] = useState<Language>("PYTHON");
  const [code, setCode] = useState<Partial<Record<Language, string>>>({});
  const problem = demoRecommendations.find((item) => item.id === id);
  if (!env.demoFeatures || !problem)
    return (
      <ComingSoon
        title="Demo problem unavailable"
        phase="This practice preview"
      />
    );
  return (
    <>
      <PageHeading
        title={problem.title}
        subtitle="An isolated practice UI preview."
      />
      <DemoNotice>
        This exercise is illustrative and is not in the published catalog. Your
        code stays in memory; no submission or evaluation request is sent.
      </DemoNotice>
      <div className="workspace-grid">
        <section className="panel">
          <DifficultyTag value={problem.difficulty} />
          <h2 className="mt-5">Standard input, standard output</h2>
          <p>
            Use this preview to explore the editor. To solve a real published
            problem, choose one from the library.
          </p>
          <div className="example-card">
            <label>Illustrative input</label>
            <pre>2 3</pre>
            <label>Illustrative output</label>
            <pre>5</pre>
          </div>
          <Link to="/problems">
            <Button type="primary">Browse real problems</Button>
          </Link>
        </section>
        <section className="panel editor-panel">
          <div className="editor-toolbar">
            <strong>Your practice space</strong>
            <Select
              aria-label="Demo language"
              value={language}
              onChange={setLanguage}
              options={languageOptions}
            />
          </div>
          <Suspense fallback={<LoadingCard />}>
            <CodeEditor
              language={language}
              value={code[language] ?? demoTemplates[language]}
              onChange={(value) =>
                setCode((old) => ({ ...old, [language]: value }))
              }
              pathKey={`demo-problem:${id}:${language}`}
            />
          </Suspense>
          <div className="editor-actions">
            <span>Demo only · no code execution</span>
            <Button disabled>Submission unavailable</Button>
          </div>
        </section>
      </div>
    </>
  );
}
