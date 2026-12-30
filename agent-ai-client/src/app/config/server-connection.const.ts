// Relative URLs: requests go to the same origin as the app and are routed by
// the Kubernetes Ingress, the nginx proxy (Docker Compose) or proxy.conf.json (ng serve).
export const CHAT_SERVICE_URL = '/api';
export const AGENT_USER_SERVICE_URL = '/api';
