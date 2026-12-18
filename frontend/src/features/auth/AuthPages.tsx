import { useState } from "react";
import { Alert, App, Button, Form, Input } from "antd";
import { LockOutlined, UserOutlined, MailOutlined } from "@ant-design/icons";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { Logo } from "../../components/AppLayout";
import { useAuth } from "./useAuth";
import { passwordError, usernamePattern, intendedPath } from "./validation";
import { normalizeError } from "../../lib/errors";
import { authHttp } from "../../lib/transport";
interface SignUpValues {
  username: string;
  email: string;
  displayName: string;
  password: string;
  confirmPassword: string;
}
export function AuthPage({ register = false }: { register?: boolean }) {
  const { user, ready, issue, signIn, signOut } = useAuth();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string>();
  const navigate = useNavigate();
  const location = useLocation();
  const { message } = App.useApp();
  const [form] = Form.useForm();
  const from = intendedPath(location.state?.from);
  if (ready && user) return <Navigate to={from} replace />;
  const submit = async (values: SignUpValues & { identifier: string }) => {
    setPending(true);
    setError(undefined);
    try {
      if (register) {
        await authHttp.post("/auth/register", {
          username: values.username.trim().toLowerCase(),
          email: values.email.trim().toLowerCase(),
          displayName: values.displayName.trim(),
          password: values.password,
        });
        message.success("Account created. Sign in to get started.");
        navigate("/signin", {
          replace: true,
          state: { registered: true, from },
        });
      } else {
        await signIn(values.identifier, values.password);
        navigate(from, { replace: true });
      }
    } catch (failure) {
      const result = normalizeError(failure);
      setError(
        result.message +
          (result.retryAfter
            ? ` Try again in ${result.retryAfter} seconds.`
            : ""),
      );
      if (result.fields.length)
        form.setFields(
          result.fields.map((field) => ({
            name: field.field,
            errors: [field.message],
          })),
        );
    } finally {
      setPending(false);
    }
  };
  const passwordRule = {
    validator: (_: unknown, value: string) => {
      const error = passwordError(value || "");
      return error ? Promise.reject(new Error(error)) : Promise.resolve();
    },
  };
  return (
    <div className="auth-page">
      <div className="auth-decoration decoration-left" aria-hidden="true">
        {"</>"}
      </div>
      <div className="auth-decoration decoration-right" aria-hidden="true">
        {"{}"}
      </div>
      <div className="auth-wrap">
        <div className="auth-brand">
          <Logo />
          <p>Practice. Compete. Improve.</p>
        </div>
        <section className="auth-card">
          <div className="auth-heading">
            <span className="eyebrow">YOUR NEXT CHAPTER</span>
            <h1>{register ? "Create your account" : "Welcome back"}</h1>
            <p>
              {register
                ? "Make room for a little progress, every day."
                : "Sign in and pick up where you left off."}
            </p>
          </div>
          {error && (
            <Alert className="mb-5" type="error" showIcon title={error} />
          )}
          {!register && (issue || location.state?.logoutUnconfirmed) && (
            <Alert
              className="mb-5"
              type="warning"
              showIcon
              title={issue || "Server logout was not confirmed."}
              action={
                <Button size="small" onClick={() => void signOut()}>
                  Retry logout
                </Button>
              }
            />
          )}
          {!register && location.state?.registered && (
            <Alert
              className="mb-5"
              type="success"
              title="Your account is ready. Sign in below."
            />
          )}
          <Form
            form={form}
            layout="vertical"
            requiredMark={false}
            onFinish={submit}
            autoComplete="on"
          >
            {register ? (
              <>
                <Form.Item
                  name="username"
                  label="Username"
                  rules={[
                    { required: true, message: "Enter a username." },
                    {
                      validator: (_, value: string) =>
                        usernamePattern.test((value || "").trim().toLowerCase())
                          ? Promise.resolve()
                          : Promise.reject(
                              new Error(
                                "Use 3–32 lowercase letters, digits or underscores.",
                              ),
                            ),
                    },
                  ]}
                >
                  <Input
                    prefix={<UserOutlined />}
                    placeholder="your_username"
                    autoComplete="username"
                  />
                </Form.Item>
                <Form.Item
                  name="email"
                  label="Email"
                  rules={[{ required: true }, { type: "email" }, { max: 254 }]}
                >
                  <Input
                    prefix={<MailOutlined />}
                    placeholder="you@example.com"
                    autoComplete="email"
                  />
                </Form.Item>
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
                  <Input
                    placeholder="What should we call you?"
                    autoComplete="nickname"
                  />
                </Form.Item>
              </>
            ) : (
              <Form.Item
                name="identifier"
                label="Username or email"
                rules={[
                  { required: true, message: "Enter your username or email." },
                ]}
              >
                <Input
                  prefix={<UserOutlined />}
                  placeholder="Enter your username"
                  autoComplete="username"
                />
              </Form.Item>
            )}
            <Form.Item
              name="password"
              label="Password"
              rules={
                register
                  ? [passwordRule]
                  : [{ required: true, message: "Enter your password." }]
              }
              extra={
                register
                  ? "At least 12 characters. Up to 72 UTF-8 bytes."
                  : undefined
              }
            >
              <Input.Password
                prefix={<LockOutlined />}
                placeholder={
                  register
                    ? "Create a strong passphrase"
                    : "Enter your password"
                }
                autoComplete={register ? "new-password" : "current-password"}
              />
            </Form.Item>
            {register && (
              <Form.Item
                name="confirmPassword"
                label="Confirm password"
                dependencies={["password"]}
                rules={[
                  { required: true },
                  {
                    validator: (_, value) =>
                      value === form.getFieldValue("password")
                        ? Promise.resolve()
                        : Promise.reject(new Error("Passwords must match.")),
                  },
                ]}
              >
                <Input.Password
                  prefix={<LockOutlined />}
                  placeholder="Re-enter your password"
                  autoComplete="new-password"
                />
              </Form.Item>
            )}
            <Button
              type="primary"
              htmlType="submit"
              block
              size="large"
              loading={pending}
            >
              {register ? "Create account" : "Sign in"}
            </Button>
          </Form>
          <p className="auth-switch">
            {register ? "Already have an account?" : "New to MeetCode?"}{" "}
            <Link to={register ? "/signin" : "/signup"} state={{ from }}>
              {register ? "Sign in" : "Create an account"}
            </Link>
          </p>
        </section>
        <Link className="auth-back" to="/">
          Back to MeetCode
        </Link>
      </div>
    </div>
  );
}
