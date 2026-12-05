import { Component, type ReactNode } from "react";
import { Button, Result } from "antd";
import { useLocation } from "react-router-dom";
class Boundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() {
    return { failed: true };
  }
  render() {
    return this.state.failed ? (
      <Result
        status="error"
        title="This page needs a fresh start"
        subTitle="We could not finish opening this view. No result or action has been assumed successful."
        extra={
          <Button onClick={() => window.location.reload()}>Reload page</Button>
        }
      />
    ) : (
      this.props.children
    );
  }
}
export function RouteBoundary({ children }: { children: ReactNode }) {
  const location = useLocation();
  return <Boundary key={location.pathname}>{children}</Boundary>;
}
