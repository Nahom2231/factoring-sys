import { useLanguage } from "../context/LanguageContext";

function CurrencySwitcher() {
    const { currency, setCurrency, usdRate, t } = useLanguage();

    return (
        <div
            className="language-switcher"
            role="group"
            aria-label={t("Switch currency")}
            title={currency === "USD" ? `1 USD = ${usdRate} ETB` : "Ethiopian Birr (ETB)"}
        >
            <button
                type="button"
                className={currency === "ETB" ? "is-selected" : ""}
                onClick={() => setCurrency("ETB")}
                aria-pressed={currency === "ETB"}
                title="Ethiopian Birr (ETB)"
            >
                ETB
            </button>
            <button
                type="button"
                className={currency === "USD" ? "is-selected" : ""}
                onClick={() => setCurrency("USD")}
                aria-pressed={currency === "USD"}
                title={`US Dollar (Export Receivables · 1 USD = ${usdRate} ETB)`}
            >
                USD
            </button>
        </div>
    );
}

export default CurrencySwitcher;
