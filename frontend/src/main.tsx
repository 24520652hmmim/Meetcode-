import React from "react";
import ReactDOM from "react-dom/client";
import { App, ConfigProvider } from "antd";
import { BrowserRouter } from "react-router-dom";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClient } from "./lib/query";
import { AuthProvider } from "./features/auth/AuthContext";
import { Router } from "./app/Router";
import "./styles/app.css";

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <ConfigProvider
      theme={{
        token: {
          colorPrimary: "#635BEB",
          colorInfo: "#635BEB",
          colorSuccess: "#16864f",
          colorWarning: "#b07912",
          colorError: "#cf4352",
          colorText: "#172033",
          colorTextSecondary: "#667085",
          colorBorder: "#E5E7EB",
          colorBgLayout: "#F7F8FC",
          borderRadius: 9,
          fontSize: 14,
          controlHeight: 40,
          fontFamily:
            'Inter, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
        },
        components: {
          Table: { headerBg: "#f7f8fc", headerColor: "#667085" },
          Button: { primaryShadow: "0 2px 4px rgba(99,91,235,.12)" },
        },
      }}
    >
      <App>
        <QueryClientProvider client={queryClient}>
          <BrowserRouter>
            <AuthProvider>
              <Router />
            </AuthProvider>
          </BrowserRouter>
        </QueryClientProvider>
      </App>
    </ConfigProvider>
  </React.StrictMode>,
);
