import { useState } from "react";
import { Button, Input } from "antd";
import Editor, { loader } from "@monaco-editor/react";
import * as monaco from "monaco-editor/editor/editor.api.js";
import "monaco-editor/languages/definitions/python/register.js";
import "monaco-editor/languages/definitions/java/register.js";
import "monaco-editor/languages/definitions/cpp/register.js";
import "monaco-editor/features/register.all.js";
import EditorWorker from "monaco-editor/editor/editor.worker.js?worker";
import type { Language } from "../lib/types";
window.MonacoEnvironment = { getWorker: () => new EditorWorker() };
loader.config({ monaco });
const editorLanguages = { PYTHON: "python", JAVA: "java", CPP: "cpp" };
export default function CodeEditor({
  value,
  onChange,
  language,
  pathKey,
  readOnly = false,
}: {
  value: string;
  onChange?: (value: string) => void;
  language: Language;
  pathKey: string;
  readOnly?: boolean;
}) {
  const [basic, setBasic] = useState(false);
  return (
    <div className="code-editor" data-testid="code-editor">
      {basic ? (
        <Input.TextArea
          className="basic-editor"
          aria-label="Your code"
          value={value}
          onChange={(event) => onChange?.(event.target.value)}
          readOnly={readOnly}
          autoSize={false}
          spellCheck={false}
        />
      ) : (
        <Editor
          height="100%"
          language={editorLanguages[language]}
          path={pathKey}
          value={value}
          onChange={(value) => onChange?.(value || "")}
          theme="vs-dark"
          loading={
            <div className="editor-loading">Opening your workspace…</div>
          }
          options={{
            fontSize: 14,
            fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace",
            minimap: { enabled: false },
            padding: { top: 20 },
            scrollBeyondLastLine: false,
            wordWrap: "on",
            automaticLayout: true,
            readOnly,
            ariaLabel: "Your code",
            tabSize: 4,
          }}
        />
      )}
      <Button
        type="text"
        size="small"
        className="editor-mode"
        onClick={() => setBasic(!basic)}
      >
        {basic ? "Code editor" : "Plain text mode"}
      </Button>
    </div>
  );
}
