import { useEffect, useState } from "react";
import {
  Alert,
  App,
  Button,
  Checkbox,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Table,
  Tabs,
  Tag,
} from "antd";
import {
  PlusOutlined,
  ReloadOutlined,
  UploadOutlined,
} from "@ant-design/icons";
import { useQuery } from "@tanstack/react-query";
import { api } from "../../lib/api";
import { queryClient } from "../../lib/query";
import { normalizeError } from "../../lib/errors";
import { useAuth } from "../auth/useAuth";
import { ErrorPanel, LoadingCard, PageHeading } from "../../components/Common";
import {
  difficultyOptions,
  languageNames,
  languageOptions,
  shortId,
  titleCase,
} from "../../lib/presentation";
import type {
  AdminProblem,
  DraftFields,
  Language,
  Skill,
  Tier,
} from "../../lib/types";
import { byteLimit, validateTestFile } from "./validation";
const defaults: DraftFields & { slug: string } = {
  slug: "",
  title: "",
  statement: "",
  constraints: "",
  difficulty: "EASY",
  skillIds: [],
  languages: ["PYTHON"],
  templates: {
    PYTHON:
      'import sys\n\ndef main():\n    # Read stdin and write stdout.\n    pass\n\nif __name__ == "__main__":\n    main()\n',
  },
  timeLimitMs: 1000,
  memoryLimitMb: 256,
  comparisonMode: "EXACT",
};
export function AdminPage() {
  const { user } = useAuth();
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<string>();
  const query = useQuery({
    queryKey: ["private", user?.id, "admin-problems", page],
    queryFn: ({ signal }) => api.adminProblems(page, signal),
  });
  const detail = useQuery({
    queryKey: ["private", user?.id, "admin-problem", selected],
    queryFn: ({ signal }) => api.adminProblem(selected!, signal),
    enabled: !!selected && selected !== "new",
  });
  const skills = useQuery({
    queryKey: ["private", user?.id, "admin-skills"],
    queryFn: ({ signal }) => api.skills(true, signal),
  });
  const changed = () => {
    void queryClient.invalidateQueries({
      queryKey: ["private", user?.id, "admin-problems"],
    });
    void queryClient.invalidateQueries({ queryKey: ["public", "problems"] });
    void queryClient.invalidateQueries({
      queryKey: ["public", "home-catalog"],
    });
  };
  return (
    <>
      <PageHeading
        title="Make room for good problems."
        subtitle="A focused authoring workspace. Draft freely, publish deliberately."
        extra={
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => setSelected("new")}
          >
            Create draft
          </Button>
        }
      />
      <Tabs
        items={[
          {
            key: "problems",
            label: "Problems",
            children: (
              <section className="panel">
                <div className="section-heading">
                  <h2>Problem catalog</h2>
                  <Button
                    icon={<ReloadOutlined />}
                    onClick={() => void query.refetch()}
                  >
                    Reload
                  </Button>
                </div>
                {query.isError ? (
                  <ErrorPanel
                    error={query.error}
                    retry={() => void query.refetch()}
                  />
                ) : (
                  <Table<AdminProblem>
                    rowKey="id"
                    loading={query.isPending}
                    dataSource={query.data?.items}
                    scroll={{ x: 650 }}
                    pagination={{
                      current: page + 1,
                      pageSize: 10,
                      total: query.data?.totalElements,
                      showSizeChanger: false,
                      onChange: (value) => setPage(value - 1),
                    }}
                    columns={[
                      {
                        title: "Title",
                        render: (_, row) => <strong>{row.draft.title}</strong>,
                      },
                      { title: "Slug", dataIndex: "slug" },
                      {
                        title: "Lifecycle",
                        dataIndex: "status",
                        render: (status) => (
                          <Tag
                            color={
                              status === "PUBLISHED"
                                ? "green"
                                : status === "ARCHIVED"
                                  ? "default"
                                  : "gold"
                            }
                          >
                            {titleCase(status)}
                          </Tag>
                        ),
                      },
                      { title: "Draft revision", dataIndex: "draftRevision" },
                      {
                        title: "Published version",
                        dataIndex: "publishedVersion",
                        render: (version) => version ?? "—",
                      },
                      {
                        title: "",
                        render: (_, row) => (
                          <Button
                            size="small"
                            onClick={() => setSelected(row.id)}
                          >
                            Edit draft
                          </Button>
                        ),
                      },
                    ]}
                  />
                )}
              </section>
            ),
          },
          {
            key: "skills",
            label: "Skill taxonomy",
            children: (
              <SkillManager
                skills={skills.data || []}
                loading={skills.isPending}
                error={skills.error}
                refresh={() => void skills.refetch()}
              />
            ),
          },
        ]}
      />
      <Drawer
        title={selected === "new" ? "Create a new draft" : "Edit problem draft"}
        open={!!selected}
        onClose={() => setSelected(undefined)}
        size={780}
        destroyOnHidden
      >
        {selected === "new" ? (
          <ProblemEditor
            key="new"
            skills={skills.data || []}
            onSaved={(problem) => {
              changed();
              setSelected(problem.id);
            }}
            onClosed={() => setSelected(undefined)}
          />
        ) : detail.isPending ? (
          <LoadingCard />
        ) : detail.isError ? (
          <ErrorPanel
            error={detail.error}
            retry={() => void detail.refetch()}
          />
        ) : detail.data ? (
          <ProblemEditor
            key={detail.data.id}
            problem={detail.data}
            skills={skills.data || []}
            onSaved={(problem) => {
              queryClient.setQueryData(
                ["private", user?.id, "admin-problem", problem.id],
                problem,
              );
              changed();
            }}
            onClosed={() => {
              changed();
              setSelected(undefined);
            }}
          />
        ) : null}
      </Drawer>
    </>
  );
}
interface ProblemEditorProps {
  problem?: AdminProblem;
  skills: Skill[];
  onSaved: (problem: AdminProblem) => void;
  onClosed: () => void;
}
function ProblemEditor({
  problem,
  skills,
  onSaved,
  onClosed,
}: ProblemEditorProps) {
  const [form] = Form.useForm<DraftFields & { slug: string }>();
  const [revision, setRevision] = useState(problem?.draftRevision);
  const [busy, setBusy] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [error, setError] = useState<unknown>();
  const [conflict, setConflict] = useState(false);
  const [visibility, setVisibility] = useState<"PUBLIC" | "HIDDEN">("PUBLIC");
  const [input, setInput] = useState<File>();
  const [output, setOutput] = useState<File>();
  const [explanation, setExplanation] = useState("");
  const { message, modal } = App.useApp();
  const languages =
    Form.useWatch("languages", form) ||
    problem?.draft.languages ||
    defaults.languages;
  const archived = problem?.status === "ARCHIVED";
  useEffect(() => {
    if (!dirty) return;
    const listener = (event: BeforeUnloadEvent) => {
      event.preventDefault();
    };
    window.addEventListener("beforeunload", listener);
    return () => window.removeEventListener("beforeunload", listener);
  }, [dirty]);
  const failed = (failure: unknown) => {
    setError(failure);
    const status = normalizeError(failure).status;
    if ([409, 428].includes(status)) setConflict(true);
  };
  const apply = (next: AdminProblem, resetForm = false) => {
    setRevision(next.draftRevision);
    onSaved(next);
    setConflict(false);
    if (resetForm) {
      form.setFieldsValue({ slug: next.slug, ...next.draft });
      setDirty(false);
    }
  };
  const reload = async (discard: boolean) => {
    if (!problem) return;
    setBusy(true);
    try {
      const next = await api.adminProblem(problem.id);
      apply(next, discard);
      setError(undefined);
    } catch (failure) {
      failed(failure);
    } finally {
      setBusy(false);
    }
  };
  const save = async (values: DraftFields & { slug: string }) => {
    setBusy(true);
    setError(undefined);
    const body: DraftFields = {
      title: values.title,
      statement: values.statement,
      constraints: values.constraints || "",
      difficulty: values.difficulty,
      skillIds: values.skillIds,
      languages: values.languages,
      templates: Object.fromEntries(
        values.languages.map((language) => [
          language,
          values.templates?.[language] || "",
        ]),
      ),
      timeLimitMs: values.timeLimitMs,
      memoryLimitMb: values.memoryLimitMb,
      comparisonMode: values.comparisonMode,
    };
    try {
      const result = problem
        ? await api.patchProblem(problem.id, revision!, body)
        : await api.createProblem({ ...body, slug: values.slug });
      apply(result, true);
      message.success("Draft saved.");
    } catch (failure) {
      failed(failure);
    } finally {
      setBusy(false);
    }
  };
  const publish = async () => {
    if (!problem || !revision || dirty) return;
    setBusy(true);
    setError(undefined);
    try {
      const published = await api.publish(problem.id, revision);
      setRevision(published.draftRevision);
      const latest = await api.adminProblem(problem.id);
      apply(latest);
      message.success(`Published version ${published.version}.`);
    } catch (failure) {
      failed(failure);
    } finally {
      setBusy(false);
    }
  };
  const archive = () =>
    modal.confirm({
      title: "Archive this problem?",
      content:
        "Archive is terminal. Public access stops, but committed versions and private artifacts are retained.",
      okText: "Archive problem",
      okButtonProps: { danger: true },
      onOk: async () => {
        setBusy(true);
        try {
          await api.archive(problem!.id, revision!);
          onClosed();
          message.success("Problem archived.");
        } catch (failure) {
          failed(failure);
        } finally {
          setBusy(false);
        }
      },
    });
  const upload = async () => {
    if (!problem || !revision) return;
    setBusy(true);
    setError(undefined);
    try {
      await Promise.all([validateTestFile(input), validateTestFile(output)]);
      const data = new FormData();
      data.append("visibility", visibility);
      data.append("inputFile", input!);
      data.append("expectedOutputFile", output!);
      if (visibility === "PUBLIC" && explanation.trim())
        data.append("explanation", explanation);
      const attached = await api.uploadCase(problem.id, revision, data);
      setRevision(attached.draftRevision);
      const next = await api.adminProblem(problem.id);
      apply(next);
      setInput(undefined);
      setOutput(undefined);
      setExplanation("");
      message.success("Test case attached to draft.");
    } catch (failure) {
      failed(failure);
    } finally {
      setBusy(false);
    }
  };
  const detach = async (caseId: string) => {
    setBusy(true);
    setError(undefined);
    try {
      await api.detachCase(problem!.id, caseId, revision!);
      const next = await api.adminProblem(problem!.id);
      apply(next);
      message.success(
        "Draft attachment removed. Committed artifacts are retained.",
      );
    } catch (failure) {
      failed(failure);
    } finally {
      setBusy(false);
    }
  };
  return (
    <>
      <div className="flex flex-wrap gap-2 mb-4">
        {problem && (
          <>
            <Tag>{problem.status}</Tag>
            <Tag>Expected revision {revision}</Tag>
            <Tag>Published v{problem.publishedVersion ?? "—"}</Tag>
          </>
        )}
      </div>
      {archived && (
        <Alert
          className="mb-4"
          type="info"
          title="Archived problems cannot be edited or republished."
        />
      )}
      {error !== undefined && (
        <div className="mb-4">
          <ErrorPanel error={error} title="Action was not confirmed" />
        </div>
      )}
      {conflict && (
        <Alert
          className="mb-4"
          type="warning"
          title="The server revision changed. Your edits are preserved."
          description={
            <>
              <p>
                Reload before retrying. Keeping edits applies your current form
                to the newly loaded revision; review it carefully.
              </p>
              <div className="flex flex-wrap gap-2">
                <Button onClick={() => void reload(false)}>
                  Reload revision, keep edits
                </Button>
                <Button onClick={() => void reload(true)}>
                  Discard edits and reload
                </Button>
              </div>
            </>
          }
        />
      )}
      <Form
        form={form}
        layout="vertical"
        initialValues={
          problem ? { slug: problem.slug, ...problem.draft } : defaults
        }
        onValuesChange={() => setDirty(true)}
        onFinish={save}
        disabled={busy || archived}
        requiredMark={false}
      >
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item
            name="title"
            label="Title"
            rules={[{ required: true }, { max: 160 }]}
          >
            <Input />
          </Form.Item>
          <Form.Item
            name="slug"
            label="Stable slug"
            rules={[
              { required: true },
              {
                pattern: /^[a-z0-9]+(?:-[a-z0-9]+)*$/,
                message: "Use lowercase words separated by hyphens.",
              },
              { max: 100 },
            ]}
          >
            <Input disabled={!!problem} />
          </Form.Item>
        </div>
        <Form.Item
          name="statement"
          label="Statement (plain text or Markdown)"
          rules={[{ required: true }, byteLimit(32768)]}
        >
          <Input.TextArea rows={5} />
        </Form.Item>
        <Form.Item
          name="constraints"
          label="Constraints"
          rules={[byteLimit(8192)]}
        >
          <Input.TextArea rows={3} />
        </Form.Item>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item
            name="difficulty"
            label="Difficulty"
            rules={[{ required: true }]}
          >
            <Select options={difficultyOptions} />
          </Form.Item>
          <Form.Item
            name="skillIds"
            label="Skills"
            rules={[{ required: true, type: "array", min: 1, max: 10 }]}
          >
            <Select
              mode="multiple"
              options={skills.map((skill) => ({
                value: skill.id,
                label: `${skill.label}${skill.active === false ? " (inactive)" : ""}`,
                disabled: skill.active === false,
              }))}
            />
          </Form.Item>
        </div>
        <Form.Item
          name="languages"
          label="Enabled languages"
          rules={[{ type: "array", required: true, min: 1 }]}
        >
          <Checkbox.Group options={languageOptions} />
        </Form.Item>
        {languages.map((language: Language) => (
          <Form.Item
            key={language}
            name={["templates", language]}
            label={`${languageNames[language]} starter template · stdin/stdout`}
            rules={[{ required: true }, byteLimit(16384)]}
          >
            <Input.TextArea
              rows={5}
              className="template-textarea"
              spellCheck={false}
            />
          </Form.Item>
        ))}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-4">
          <Form.Item
            name="timeLimitMs"
            label="Time per test (ms)"
            rules={[{ required: true }]}
          >
            <InputNumber
              min={100}
              max={10000}
              precision={0}
              style={{ width: "100%" }}
            />
          </Form.Item>
          <Form.Item
            name="memoryLimitMb"
            label="Memory limit (MiB)"
            rules={[{ required: true }]}
          >
            <InputNumber
              min={32}
              max={1024}
              precision={0}
              style={{ width: "100%" }}
            />
          </Form.Item>
        </div>
        <Form.Item
          name="comparisonMode"
          label="Output comparison"
          rules={[{ required: true }]}
        >
          <Select
            options={[
              {
                value: "EXACT",
                label: "Exact after line-ending normalization",
              },
              {
                value: "TRIM_TRAILING_WHITESPACE",
                label: "Trim trailing spaces/tabs per line",
              },
            ]}
          />
        </Form.Item>
        <div className="flex flex-wrap gap-2">
          <Button type="primary" htmlType="submit" loading={busy}>
            Save draft
          </Button>
          {problem && (
            <Button
              onClick={() => void publish()}
              disabled={dirty || conflict || busy || archived}
            >
              Publish saved revision
            </Button>
          )}
          {problem && (
            <Button danger onClick={archive} disabled={busy || archived}>
              Archive
            </Button>
          )}
        </div>
        {dirty && problem && (
          <p className="privacy-note">
            Save your field changes before publishing. Test uploads attach to
            the server draft.
          </p>
        )}
      </Form>
      {problem && (
        <section className="admin-cases">
          <div className="section-heading">
            <h2>Private test case attachments</h2>
            <Tag>{problem.testCaseIds.length} draft attachments</Tag>
          </div>
          <p>
            At least one public and one hidden case are required to publish.
            Existing case visibility/content is intentionally not returned by
            this authoring DTO.
          </p>
          <div className="case-id-list">
            {problem.testCaseIds.map((id) => (
              <div key={id}>
                <code>{shortId(id)}</code>
                <Popconfirm
                  title="Detach from draft only?"
                  description="Committed versions keep their immutable bytes."
                  onConfirm={() => detach(id)}
                >
                  <Button size="small" danger disabled={busy || archived}>
                    Detach
                  </Button>
                </Popconfirm>
              </div>
            ))}
          </div>
          <label className="input-label" htmlFor="case-visibility">
            New case visibility
          </label>
          <Select
            id="case-visibility"
            value={visibility}
            options={[
              { value: "PUBLIC", label: "Public example" },
              { value: "HIDDEN", label: "Hidden case" },
            ]}
            onChange={setVisibility}
            disabled={busy || archived}
            style={{ width: "100%", marginBottom: 12 }}
          />
          <div className="file-pair">
            <label>
              Input file
              <input
                type="file"
                accept="text/plain,.txt"
                aria-label="Input test file"
                disabled={busy || archived}
                key={`input-${revision}`}
                onChange={(event) => setInput(event.target.files?.[0])}
              />
            </label>
            <label>
              Expected output file
              <input
                type="file"
                accept="text/plain,.txt"
                aria-label="Expected output test file"
                disabled={busy || archived}
                key={`output-${revision}`}
                onChange={(event) => setOutput(event.target.files?.[0])}
              />
            </label>
          </div>
          {visibility === "PUBLIC" && (
            <Input.TextArea
              aria-label="Public explanation"
              placeholder="Optional public explanation"
              value={explanation}
              maxLength={4096}
              onChange={(event) => setExplanation(event.target.value)}
              className="mt-3"
            />
          )}
          <Button
            className="mt-3"
            icon={<UploadOutlined />}
            loading={busy}
            disabled={archived || conflict || !input || !output}
            onClick={() => void upload()}
          >
            Attach test case
          </Button>
          <p className="privacy-note">
            UTF-8 only · 1 MiB per file · no direct storage URLs or hidden
            contents displayed.
          </p>
        </section>
      )}
    </>
  );
}
function SkillManager({
  skills,
  loading,
  error,
  refresh,
}: {
  skills: Skill[];
  loading: boolean;
  error: unknown;
  refresh: () => void;
}) {
  const [editing, setEditing] = useState<Skill | "new">();
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<unknown>();
  const { message } = App.useApp();
  const changed = () => {
    refresh();
    void queryClient.invalidateQueries({ queryKey: ["public", "skills"] });
  };
  const save = async (values: { id: string; label: string; tier: Tier }) => {
    setBusy(true);
    setFailure(undefined);
    try {
      if (editing === "new") await api.createSkill(values);
      else
        await api.patchSkill(editing!.id, {
          label: values.label,
          tier: values.tier,
        });
      setEditing(undefined);
      changed();
      message.success("Skill taxonomy updated.");
    } catch (error) {
      setFailure(error);
    } finally {
      setBusy(false);
    }
  };
  const deactivate = async (skill: Skill) => {
    try {
      await api.deactivateSkill(skill.id);
      changed();
      message.success("Skill deactivated. Historical snapshots are unchanged.");
    } catch (error) {
      setFailure(error);
    }
  };
  return (
    <section className="panel">
      <div className="section-heading">
        <h2>Stable skills, clear labels</h2>
        <Button
          type="primary"
          icon={<PlusOutlined />}
          onClick={() => {
            setFailure(undefined);
            setEditing("new");
          }}
        >
          Create skill
        </Button>
      </div>
      {error ? (
        <ErrorPanel error={error} retry={refresh} />
      ) : (
        <Table<Skill>
          rowKey="id"
          loading={loading}
          dataSource={skills}
          scroll={{ x: 600 }}
          pagination={{ pageSize: 10 }}
          columns={[
            { title: "ID", dataIndex: "id" },
            { title: "Label", dataIndex: "label" },
            { title: "Tier", dataIndex: "tier", render: titleCase },
            {
              title: "State",
              dataIndex: "active",
              render: (active) => (
                <Tag color={active ? "green" : "default"}>
                  {active ? "Active" : "Inactive"}
                </Tag>
              ),
            },
            {
              title: "",
              render: (_, skill) => (
                <div className="flex gap-2">
                  <Button
                    size="small"
                    onClick={() => {
                      setFailure(undefined);
                      setEditing(skill);
                    }}
                  >
                    Edit
                  </Button>
                  <Popconfirm
                    title="Deactivate this skill?"
                    onConfirm={() => deactivate(skill)}
                  >
                    <Button size="small" disabled={!skill.active}>
                      Deactivate
                    </Button>
                  </Popconfirm>
                </div>
              ),
            },
          ]}
        />
      )}
      {failure !== undefined && !editing && (
        <ErrorPanel error={failure} title="Taxonomy action not confirmed" />
      )}
      <Modal
        title={
          editing === "new" ? "Create a skill" : "Edit skill label and tier"
        }
        open={!!editing}
        onCancel={() => setEditing(undefined)}
        footer={null}
        destroyOnHidden
      >
        <Form
          layout="vertical"
          key={typeof editing === "object" ? editing.id : "new"}
          initialValues={
            typeof editing === "object" ? editing : { tier: "FUNDAMENTAL" }
          }
          onFinish={save}
          requiredMark={false}
        >
          {failure !== undefined && <ErrorPanel error={failure} />}
          <Form.Item
            name="id"
            label="Stable skill ID"
            rules={[
              { required: true },
              { pattern: /^[a-z0-9]+(?:-[a-z0-9]+)*$/ },
              { max: 100 },
            ]}
          >
            <Input disabled={editing !== "new"} />
          </Form.Item>
          <Form.Item
            name="label"
            label="Display label"
            rules={[{ required: true }, { max: 80 }]}
          >
            <Input />
          </Form.Item>
          <Form.Item name="tier" label="Tier" rules={[{ required: true }]}>
            <Select
              options={["FUNDAMENTAL", "INTERMEDIATE", "ADVANCED"].map(
                (value) => ({ value, label: titleCase(value) }),
              )}
            />
          </Form.Item>
          <Button type="primary" htmlType="submit" loading={busy}>
            Save skill
          </Button>
        </Form>
      </Modal>
    </section>
  );
}
