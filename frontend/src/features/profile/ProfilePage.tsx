import { useState } from "react";
import {
  App,
  Avatar,
  Button,
  Descriptions,
  Form,
  Input,
  Modal,
  Table,
  Tag,
} from "antd";
import { EditOutlined } from "@ant-design/icons";
import { useQuery } from "@tanstack/react-query";
import { api } from "../../lib/api";
import { queryClient } from "../../lib/query";
import { env } from "../../lib/env";
import { useAuth } from "../auth/useAuth";
import { ErrorPanel, LoadingCard, PageHeading } from "../../components/Common";
import { dateTime, shortId } from "../../lib/presentation";
import { DemoSkillsPanel } from "../recommendations/SkillsPanel";
import type { RatingHistory } from "../../lib/types";
export function ProfilePage() {
  const { user, setProfile } = useAuth();
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<unknown>();
  const { message } = App.useApp();
  const profile = useQuery({
    queryKey: ["private", user?.id, "profile"],
    queryFn: ({ signal }) => api.me(signal),
    initialData: user,
  });
  const history = useQuery({
    queryKey: ["private", user?.id, "rating-history", page],
    queryFn: ({ signal }) => api.ratings(user!.id, page, signal),
  });
  const save = async (values: { displayName: string }) => {
    setSaving(true);
    setError(undefined);
    try {
      const updated = await api.patchProfile(values.displayName.trim());
      setProfile(updated);
      queryClient.setQueryData(["private", user?.id, "profile"], updated);
      setEditing(false);
      message.success("Display name updated.");
    } catch (failure) {
      setError(failure);
    } finally {
      setSaving(false);
    }
  };
  if (profile.isPending) return <LoadingCard />;
  if (profile.isError || !profile.data)
    return (
      <ErrorPanel error={profile.error} retry={() => void profile.refetch()} />
    );
  const person = profile.data;
  return (
    <>
      <PageHeading
        title="Your space to grow."
        subtitle="Your account, your progress, your next chapter."
      />
      <section className="panel profile-card">
        <div className="profile-identity">
          <Avatar
            size={80}
            style={{ background: "#eeecff", color: "#635beb", fontSize: 30 }}
          >
            {[...person.displayName][0]}
          </Avatar>
          <div>
            <h2>{person.displayName}</h2>
            <p>@{person.username}</p>
            <Tag color="purple">{person.roles.join(" · ")}</Tag>
          </div>
          <Button
            icon={<EditOutlined />}
            onClick={() => {
              setError(undefined);
              setEditing(true);
            }}
          >
            Edit profile
          </Button>
        </div>
        <div className="profile-facts">
          <div>
            <span>Current rating</span>
            <strong>{person.rating.toLocaleString()}</strong>
          </div>
          <div>
            <span>Member since</span>
            <strong>
              {new Intl.DateTimeFormat("en", {
                month: "short",
                year: "numeric",
              }).format(new Date(person.createdAt))}
            </strong>
          </div>
          <div>
            <span>Practice philosophy</span>
            <strong>One step at a time.</strong>
          </div>
        </div>
      </section>
      <div className="profile-grid">
        <section className="panel">
          <h2>Account details</h2>
          <Descriptions
            column={1}
            items={[
              { key: "username", label: "Username", children: person.username },
              { key: "email", label: "Email", children: person.email },
              {
                key: "updated",
                label: "Last updated",
                children: dateTime(person.updatedAt),
              },
            ]}
          />
          <p className="privacy-note">
            Your email stays private. Only your display name can be edited here.
          </p>
        </section>
        <section className="panel">
          <div className="section-heading">
            <h2>Rating history</h2>
          </div>
          {history.isError ? (
            <ErrorPanel
              error={history.error}
              retry={() => void history.refetch()}
            />
          ) : (
            <Table<RatingHistory>
              rowKey="id"
              size="small"
              loading={history.isPending}
              dataSource={history.data?.items}
              scroll={{ x: 450 }}
              pagination={{
                current: page + 1,
                pageSize: 10,
                total: history.data?.totalElements,
                showSizeChanger: false,
                onChange: (value) => setPage(value - 1),
              }}
              locale={{
                emptyText:
                  "No rating events yet. Battle updates will appear when supported.",
              }}
              columns={[
                { title: "Battle", dataIndex: "battleId", render: shortId },
                { title: "Before", dataIndex: "oldRating" },
                { title: "After", dataIndex: "newRating" },
                { title: "Date", dataIndex: "createdAt", render: dateTime },
              ]}
            />
          )}
        </section>
      </div>
      {env.demoFeatures ? (
        <DemoSkillsPanel />
      ) : (
        <section className="panel">
          <h2>Your skills</h2>
          <p>
            Skill analytics will be available when Recommendation Service is
            connected. No mastery score is inferred from submission counts.
          </p>
        </section>
      )}
      <Modal
        title="Edit your profile"
        open={editing}
        onCancel={() => setEditing(false)}
        footer={null}
        destroyOnHidden
      >
        <Form
          layout="vertical"
          initialValues={{ displayName: person.displayName }}
          onFinish={save}
          requiredMark={false}
        >
          {error !== undefined && (
            <div className="mb-4">
              <ErrorPanel error={error} title="Profile was not updated" />
            </div>
          )}
          <Form.Item
            name="displayName"
            label="Display name"
            rules={[
              { required: true },
              {
                validator: (_, value: string) =>
                  (value || "").trim() && [...value.trim()].length <= 80
                    ? Promise.resolve()
                    : Promise.reject(new Error("Use 1–80 characters.")),
              },
            ]}
          >
            <Input autoComplete="nickname" />
          </Form.Item>
          <Button type="primary" htmlType="submit" loading={saving}>
            Save display name
          </Button>
        </Form>
      </Modal>
    </>
  );
}
