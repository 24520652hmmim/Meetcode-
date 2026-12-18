import { useEffect, useMemo, useState } from "react";
import { Button, Input, Select, Table, Tag } from "antd";
import {
  SearchOutlined,
  ReloadOutlined,
  CodeOutlined,
  PlusOutlined,
} from "@ant-design/icons";
import { useQuery } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router-dom";
import { api } from "../../lib/api";
import { useDebounced } from "../../lib/useDebounced";
import {
  DifficultyTag,
  ErrorPanel,
  PageHeading,
} from "../../components/Common";
import { difficultyOptions, languageOptions } from "../../lib/presentation";
import { useAuth } from "../auth/useAuth";
import type { ProblemSummary } from "../../lib/types";
export function ProblemsPage() {
  const [params, setParams] = useSearchParams();
  const [text, setText] = useState(params.get("q") || "");
  const debounced = useDebounced(text);
  const { user } = useAuth();
  const filters = useMemo(
    () => ({
      q: params.get("q") || undefined,
      difficulty: params.get("difficulty") || undefined,
      skillId: params.getAll("skillId"),
      language: params.get("language") || undefined,
      page: Math.max(0, Number(params.get("page")) || 0),
      size: 20,
      sort: params.get("sort") || "publishedAt,desc",
    }),
    [params],
  );
  const change = (key: string, value?: string | string[]) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      next.delete(key);
      if (Array.isArray(value)) value.forEach((item) => next.append(key, item));
      else if (value) next.set(key, value);
      if (key !== "page") next.delete("page");
      return next;
    });
  useEffect(() => {
    if (
      debounced.trim() !== text.trim() ||
      debounced.trim() === (params.get("q") || "")
    )
      return;
    setParams(
      (previous) => {
        const next = new URLSearchParams(previous);
        next.delete("page");
        if (debounced.trim()) next.set("q", debounced.trim());
        else next.delete("q");
        return next;
      },
      { replace: true },
    );
  }, [debounced, params, setParams, text]);
  const catalog = useQuery({
    queryKey: ["public", "problems", filters],
    queryFn: ({ signal }) => api.problems(filters, signal),
  });
  const skills = useQuery({
    queryKey: ["public", "skills"],
    queryFn: ({ signal }) => api.skills(false, signal),
  });
  const labels = new Map(skills.data?.map((skill) => [skill.id, skill.label]));
  return (
    <>
      <PageHeading
        title="Find your next challenge"
        subtitle="A little curiosity. A fresh problem. A step forward."
        extra={
          user?.roles.includes("ADMIN") && (
            <Link to="/admin/problems">
              <Button type="primary" icon={<PlusOutlined />}>
                Manage problems
              </Button>
            </Link>
          )
        }
      />
      <div className="catalog-intro">
        <span className="eyebrow">THE PROBLEM LIBRARY</span>
        <p>Pick a topic. Find your flow.</p>
        <CodeOutlined aria-hidden="true" />
      </div>
      <section className="panel catalog-panel">
        <div className="catalog-filters">
          <Input
            aria-label="Search by title prefix"
            prefix={<SearchOutlined />}
            placeholder="Search by title prefix…"
            maxLength={100}
            value={text}
            onChange={(event) => setText(event.target.value)}
            allowClear
          />
          <Select
            aria-label="Filter difficulty"
            placeholder="All difficulties"
            allowClear
            value={filters.difficulty}
            options={difficultyOptions}
            onChange={(value) => change("difficulty", value)}
          />
          <Select
            aria-label="Filter skills"
            mode="multiple"
            placeholder="All skills"
            value={filters.skillId}
            maxTagCount="responsive"
            loading={skills.isPending}
            options={skills.data?.map((skill) => ({
              value: skill.id,
              label: skill.label,
            }))}
            onChange={(value) => change("skillId", value)}
          />
          <Select
            aria-label="Filter language"
            placeholder="All languages"
            allowClear
            value={filters.language}
            options={languageOptions}
            onChange={(value) => change("language", value)}
          />
          <Button
            icon={<ReloadOutlined />}
            onClick={() => {
              setText("");
              setParams({});
            }}
          >
            Reset
          </Button>
        </div>
        <div className="catalog-meta">
          <span>
            {catalog.data
              ? `${catalog.data.totalElements} published challenges`
              : "Published challenges"}
          </span>
          <Select
            aria-label="Sort problems"
            variant="borderless"
            value={filters.sort}
            options={[
              { value: "publishedAt,desc", label: "Newest first" },
              { value: "title,asc", label: "Title A–Z" },
            ]}
            onChange={(value) => change("sort", value)}
          />
        </div>
        {skills.isError && (
          <div className="mb-4">
            <ErrorPanel
              error={skills.error}
              title="Skill filters unavailable"
              retry={() => void skills.refetch()}
            />
          </div>
        )}
        {catalog.isError ? (
          <ErrorPanel
            error={catalog.error}
            retry={() => void catalog.refetch()}
            title="Could not load published problems"
          />
        ) : (
          <Table<ProblemSummary>
            rowKey="id"
            loading={catalog.isPending}
            dataSource={catalog.data?.items}
            scroll={{ x: 700 }}
            pagination={{
              current: filters.page + 1,
              pageSize: 20,
              total: catalog.data?.totalElements,
              showSizeChanger: false,
              onChange: (page) => change("page", String(page - 1)),
              showTotal: (total) => `${total} problems`,
            }}
            locale={{ emptyText: "No published problems match these filters." }}
            columns={[
              {
                title: "#",
                width: 60,
                render: (_, __, index) =>
                  String(filters.page * 20 + index + 1).padStart(2, "0"),
              },
              {
                title: "Problem",
                dataIndex: "title",
                render: (title, row) => (
                  <Link className="problem-title" to={`/problems/${row.id}`}>
                    {title}
                    <small>Version {row.version}</small>
                  </Link>
                ),
              },
              {
                title: "Difficulty",
                dataIndex: "difficulty",
                width: 120,
                render: (value) => <DifficultyTag value={value} />,
              },
              {
                title: "Skills",
                dataIndex: "skillIds",
                render: (ids: string[]) => (
                  <div className="skill-tags">
                    {ids.map((id) => (
                      <Tag key={id}>{labels.get(id) || id}</Tag>
                    ))}
                  </div>
                ),
              },
              {
                title: "",
                width: 90,
                render: (_, row) => (
                  <Link to={`/problems/${row.id}`}>
                    <Button size="small">Solve</Button>
                  </Link>
                ),
              },
            ]}
          />
        )}
      </section>
    </>
  );
}
