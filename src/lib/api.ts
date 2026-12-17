// Zyora has one production backend. Do not allow environment overrides to split app data.
export const API_URL = "https://zyora-group-voice-chat.onrender.com";

export const apiUrl = (path: string) => {
  const cleanPath = path.startsWith("/") ? path : `/${path}`;
  return `${API_URL.replace(/\/$/, "")}${cleanPath}`;
};

export default API_URL;
