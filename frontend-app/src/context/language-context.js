import { createContext } from "react";

const defaultLanguageContext = {
    language: "en",
    setLanguage: () => {},
    t: (text) => text
};

const LanguageContext = createContext(defaultLanguageContext);

export default LanguageContext;
