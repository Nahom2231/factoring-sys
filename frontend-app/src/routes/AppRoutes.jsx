import { Suspense, lazy, useEffect, useState } from "react";
import { Navigate, Route, Routes, useNavigate } from "react-router-dom";
import { useAuth } from "../context/useAuth";
import { useLanguage } from "../context/LanguageContext";
import MainLayout from "../layouts/MainLayout";

const AuditLogsPage = lazy(() => import("../pages/AuditLogsPage"));
const ApiKeysPage = lazy(() => import("../pages/ApiKeysPage"));
const AdminUsersPage = lazy(() => import("../pages/AdminUsersPage"));
const CompaniesPage = lazy(() => import("../pages/CompaniesPage"));
const CreditAssessmentsPage = lazy(() => import("../pages/CreditAssessmentsPage"));
const DashboardPage = lazy(() => import("../pages/DashboardPage"));
const FactoringDealsPage = lazy(() => import("../pages/FactoringDealPage"));
const InvoicesPage = lazy(() => import("../pages/InvoicesPage"));
const LoginPage = lazy(() => import("../pages/LoginPage"));
const PaymentsPage = lazy(() => import("../pages/PaymentsPage"));
const RegisterPage = lazy(() => import("../pages/RegisterPage"));
const ForgotPasswordPage = lazy(() => import("../pages/ForgotPasswordPage"));
const ResetPasswordPage = lazy(() => import("../pages/ResetPasswordPage"));

function PageFallback() {
    return (
        <div className="full-page-state" role="status">
            <span className="loading-spinner" />
        </div>
    );
}

function ProtectedPage({ children, allowedRoles }) {
    const { user, loading, error, isAuthenticated, logout, retryUserLoad } = useAuth();
    const { t } = useLanguage();
    const navigate = useNavigate();
    const [slowWake, setSlowWake] = useState(false);

    useEffect(() => {
        if (!loading) {
            return undefined;
        }
        const timer = window.setTimeout(() => setSlowWake(true), 4000);
        return () => window.clearTimeout(timer);
    }, [loading]);

    const handleRetry = () => {
        setSlowWake(false);
        retryUserLoad();
    };

    const handleBackToSignIn = () => {
        logout();
        navigate("/", { replace: true });
    };

    if (loading) {
        return (
            <div className="full-page-state" role="status">
                <span className="loading-spinner" />
                <span>{t("Preparing your secure workspace…")}</span>
                {slowWake && (
                    <>
                        <p className="workspace-loading-note">
                            {t("Waking up the server—this can take up to a minute after inactivity…")}
                        </p>
                        <button
                            type="button"
                            className="button button-secondary"
                            onClick={handleBackToSignIn}
                        >
                            {t("Back to sign in")}
                        </button>
                    </>
                )}
            </div>
        );
    }

    if (!isAuthenticated) {
        return <Navigate to="/" replace />;
    }

    if (error || !user) {
        return (
            <div className="full-page-state" role="alert">
                <p>{t(error || "Unable to verify your account.")}</p>
                <div className="full-page-actions">
                    <button type="button" className="button button-primary" onClick={handleRetry}>
                        {t("Retry")}
                    </button>
                    <button type="button" className="button button-secondary" onClick={handleBackToSignIn}>
                        {t("Back to sign in")}
                    </button>
                </div>
            </div>
        );
    }

    if (
        allowedRoles &&
        user.role !== "ADMIN" &&
        !allowedRoles.includes(user.role)
    ) {
        return <Navigate to="/dashboard" replace />;
    }

    return <MainLayout>{children}</MainLayout>;
}

function AppRoutes() {
    return (
        <Suspense fallback={<PageFallback />}>
            <Routes>
                <Route path="/" element={<LoginPage />} />
                <Route path="/register" element={<RegisterPage />} />
                <Route path="/forgot-password" element={<ForgotPasswordPage />} />
                <Route path="/reset-password" element={<ResetPasswordPage />} />
                <Route
                    path="/dashboard"
                    element={
                        <ProtectedPage>
                            <DashboardPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/companies"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN"]}>
                            <CompaniesPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/invoices"
                    element={
                        <ProtectedPage>
                            <InvoicesPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/payments"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN", "FINANCE_OFFICER"]}>
                            <PaymentsPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/audit"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN"]}>
                            <AuditLogsPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/api-keys"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN"]}>
                            <ApiKeysPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/users"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN"]}>
                            <AdminUsersPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/credit"
                    element={
                        <ProtectedPage allowedRoles={["ADMIN", "CREDIT_ANALYST"]}>
                            <CreditAssessmentsPage />
                        </ProtectedPage>
                    }
                />
                <Route
                    path="/factoring"
                    element={
                        <ProtectedPage
                            allowedRoles={[
                                "ADMIN",
                                "FACTORING_OFFICER",
                                "FINANCE_OFFICER"
                            ]}
                        >
                            <FactoringDealsPage />
                        </ProtectedPage>
                    }
                />
                <Route path="*" element={<Navigate to="/dashboard" replace />} />
            </Routes>
        </Suspense>
    );
}

export default AppRoutes;
