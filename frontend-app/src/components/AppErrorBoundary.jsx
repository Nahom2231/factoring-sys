import { Component } from "react";

class AppErrorBoundary extends Component {
    constructor(props) {
        super(props);
        this.state = { hasError: false, message: "" };
    }

    static getDerivedStateFromError(error) {
        return {
            hasError: true,
            message: error?.message || "An unexpected interface error occurred."
        };
    }

    render() {
        if (this.state.hasError) {
            return (
                <div className="full-page-state" role="alert">
                    <h2 style={{ margin: 0, fontSize: "20px", fontWeight: 750 }}>
                        Something went wrong
                    </h2>
                    <p className="workspace-loading-note">{this.state.message}</p>
                    <div className="full-page-actions">
                        <button
                            type="button"
                            className="button button-primary"
                            onClick={() => window.location.reload()}
                        >
                            Reload page
                        </button>
                    </div>
                </div>
            );
        }

        return this.props.children;
    }
}

export default AppErrorBoundary;
