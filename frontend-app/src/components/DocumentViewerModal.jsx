import { useEffect, useState } from "react";
import { useLanguage } from "../context/LanguageContext";

function DocumentViewerModal({ title, subtitle, loadBlob, filename = "document", onClose }) {
    const { t } = useLanguage();
    const [objectUrl, setObjectUrl] = useState("");
    const [mimeType, setMimeType] = useState("");
    const [loading, setLoading] = useState(true);
    const [errorMessage, setErrorMessage] = useState("");

    useEffect(() => {
        let active = true;
        let createdUrl = "";

        loadBlob()
            .then((blob) => {
                if (!active) return;
                createdUrl = URL.createObjectURL(blob);
                setObjectUrl(createdUrl);
                setMimeType(blob.type || "application/octet-stream");
            })
            .catch((error) => {
                if (!active) return;
                setErrorMessage(
                    error.response?.data?.detail
                    || error.response?.data?.message
                    || "Could not load the uploaded document."
                );
            })
            .finally(() => {
                if (active) setLoading(false);
            });

        return () => {
            active = false;
            if (createdUrl) {
                URL.revokeObjectURL(createdUrl);
            }
        };
    }, [loadBlob]);

    const isImage = mimeType.startsWith("image/");
    const isPdf = mimeType === "application/pdf";

    return (
        <div className="modal-backdrop" role="dialog" aria-modal="true" onClick={onClose}>
            <div className="modal-container modal-xl" onClick={(event) => event.stopPropagation()}>
                <div className="modal-header">
                    <div>
                        <h3>{t(title)}</h3>
                        {subtitle && <p>{subtitle}</p>}
                    </div>
                    <button
                        type="button"
                        className="modal-close-btn"
                        onClick={onClose}
                        aria-label={t("Close")}
                    >
                        ✕
                    </button>
                </div>
                <div className="modal-body">
                    {loading && (
                        <p className="module-state" role="status">{t("Loading document…")}</p>
                    )}
                    {!loading && errorMessage && (
                        <div className="module-state module-state-error" role="alert">
                            {t(errorMessage)}
                        </div>
                    )}
                    {!loading && !errorMessage && objectUrl && (
                        isImage ? (
                            <div className="document-preview-frame">
                                <img src={objectUrl} alt={title} className="document-preview-image" />
                            </div>
                        ) : isPdf ? (
                            <iframe
                                title={title}
                                src={objectUrl}
                                className="document-preview-pdf"
                            />
                        ) : (
                            <p className="module-state">
                                {t("Preview is unavailable for this file type. Use Download to open it.")}
                            </p>
                        )
                    )}
                </div>
                <div className="modal-footer">
                    <button type="button" className="button button-secondary" onClick={onClose}>
                        {t("Close")}
                    </button>
                    {objectUrl && (
                        <a
                            className="button button-primary"
                            href={objectUrl}
                            download={filename}
                            style={{ display: "inline-flex", alignItems: "center", textDecoration: "none" }}
                        >
                            {t("Download file")}
                        </a>
                    )}
                </div>
            </div>
        </div>
    );
}

export default DocumentViewerModal;
