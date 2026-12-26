import { io, Socket } from "socket.io-client";
import { API_URL } from "@/src/lib/api";

// The Owner Panel uses the same backend and the same action envelope as Zyora.
const SOCKET_URL = API_URL;

const categoryFor = (action: string): string => {
  const value = action.toLowerCase();
  if (value.startsWith("owner_")) return "owner_panel";
  if (value.startsWith("room_") || value.startsWith("zyora_room_")) return "room";
  if (value.includes("gift")) return "gifts";
  if (value.includes("wallet") || value.includes("coin") || value.includes("diamond")) return "wallet";
  if (value.includes("level") || value.includes("exp")) return "level";
  if (value.includes("profile") || value.includes("avatar") || value.includes("dp")) return "profile";
  if (value.includes("leaderboard")) return "leaderboard";
  if (value.includes("seller")) return "seller_center";
  if (value.includes("follow") || value.includes("friend") || value.includes("social")) return "social";
  if (value.startsWith("home_") || value.includes("banner")) return "homepage";
  if (value.includes("message") || value.includes("chat")) return "message";
  if (value.includes("game") || value.includes("lucky") || value.includes("dragon")) return "games";
  if (value.includes("task")) return "tasks";
  return "owner_panel";
};

export const socket: Socket = io(SOCKET_URL, {
  transports: ["websocket"],
  autoConnect: false,
  reconnection: true,
  reconnectionAttempts: Infinity,
  reconnectionDelay: 1000,
  reconnectionDelayMax: 5000,
});

// Compatibility boundary: Owner Panel components can keep their existing
// action names, while every command is transmitted as zyora_event.
// Incoming universal packets are translated back to the existing local
// listener contract so pages update only for their selected action.
const rawEmit = socket.emit.bind(socket);
(socket as any).emit = (event: string, ...args: any[]) => {
  if (typeof event !== "string" || event === "zyora_event" ||
      ["connect", "disconnect", "disconnecting", "newListener", "removeListener"].includes(event)) {
    return rawEmit(event as any, ...args);
  }
  const maybeAck = args.length && typeof args[args.length - 1] === "function" ? args.pop() : undefined;
  const payload = args.length ? args[0] : {};
  const envelope = {
    category: categoryFor(event),
    action: event,
    payload: payload && typeof payload === "object" ? payload : { value: payload },
  };
  return maybeAck
    ? rawEmit("zyora_event", envelope, maybeAck)
    : rawEmit("zyora_event", envelope);
};

const rawOnevent = (socket as any).onevent.bind(socket);
(socket as any).onevent = (packet: any) => {
  const data = packet?.data;
  if (Array.isArray(data) && data[0] === "zyora_event" &&
      data[1] && typeof data[1].action === "string") {
    const envelope = data[1];
    packet = { ...packet, data: [envelope.action, envelope.payload ?? {}] };
  }
  return rawOnevent(packet);
};

export default socket;
