import 'dotenv/config';
import express from 'express';
import http from 'http';
import path from 'path';
import { fileURLToPath } from 'url';
import { WebSocketServer, WebSocket } from 'ws';
import { createServer as createViteServer } from 'vite';
import { GoogleGenAI, ThinkingLevel, Type } from '@google/genai';
import {
  CINEMA_AMBER_WATCHLIST,
  HouseholdPing,
  MovieItem,
  PingTone,
  RoomState,
  VoteOption,
} from './src/types.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;

function getGenAIClient() {
  return new GoogleGenAI({
    apiKey: process.env.GEMINI_API_KEY,
    httpOptions: {
      headers: {
        'User-Agent': 'aistudio-build',
      },
    },
  });
}

const AVATAR_TONES = [
  'bg-amber-500/20 text-amber-300 border-amber-500/40',
  'bg-orange-500/20 text-orange-300 border-orange-500/40',
  'bg-yellow-500/20 text-yellow-300 border-yellow-500/40',
  'bg-rose-500/20 text-rose-300 border-rose-500/40',
];

const rooms = new Map<string, RoomState>();

interface ClientSocketMeta {
  ws: WebSocket;
  roomCode: string | null;
  userId: string | null;
}

const clients = new Map<WebSocket, ClientSocketMeta>();

function getOrCreateRoom(rawCode: string): RoomState {
  const roomCode = rawCode.trim().toUpperCase().slice(0, 4) || 'AMBR';
  let room = rooms.get(roomCode);
  if (!room) {
    room = {
      roomCode,
      watchlistName: 'Cinema Amber Curated Collection',
      deck: CINEMA_AMBER_WATCHLIST.map((item) => ({ ...item })),
      participants: {},
      votes: {},
      matchedMovieId: null,
      matchedByNames: [],
      matchedAt: null,
      lastPing: null,
      tieBreaker: {
        status: 'idle',
        candidateIds: [],
        moodQuestion: '',
        moodOptions: [],
        moodAnswers: {},
      },
    };
    rooms.set(roomCode, room);
  }
  return room;
}

function broadcastToRoom(roomCode: string, payload: unknown) {
  const message = JSON.stringify(payload);
  for (const [ws, meta] of clients.entries()) {
    if (meta.roomCode === roomCode && ws.readyState === WebSocket.OPEN) {
      ws.send(message);
    }
  }
}

function computeOverlapCandidates(room: RoomState): MovieItem[] {
  const participantIds = Object.keys(room.participants);

  // 1. Strict "Maybe" or "Yes/Maybe" overlaps where >= 2 participants voted 'maybe' or 'yes' (and nobody passed)
  const strongOverlaps = room.deck.filter((movie) => {
    const movieVotes = room.votes[movie.id] || {};
    const voters = Object.keys(movieVotes);
    if (voters.length < 2) return false;
    const hasPass = voters.some((uid) => movieVotes[uid] === 'pass');
    const maybeOrYesCount = voters.filter(
      (uid) => movieVotes[uid] === 'maybe' || movieVotes[uid] === 'yes'
    ).length;
    return !hasPass && maybeOrYesCount >= 2;
  });

  if (strongOverlaps.length >= 2) {
    return strongOverlaps;
  }

  // 2. Titles with at least one 'maybe' or 'yes' and no 'pass'
  const anyPositive = room.deck.filter((movie) => {
    const movieVotes = room.votes[movie.id] || {};
    const values = Object.values(movieVotes);
    return (
      values.some((v) => v === 'maybe' || v === 'yes') &&
      !values.some((v) => v === 'pass')
    );
  });

  if (anyPositive.length >= 2) {
    return anyPositive;
  }

  // 3. Any title with at least one 'maybe' or 'yes' even if someone passed, or fallback to top 4 deck titles
  const anyMaybeOrYes = room.deck.filter((movie) => {
    const movieVotes = room.votes[movie.id] || {};
    return Object.values(movieVotes).some((v) => v === 'maybe' || v === 'yes');
  });

  if (anyMaybeOrYes.length >= 2) {
    return anyMaybeOrYes;
  }

  return room.deck.slice(0, Math.min(5, room.deck.length));
}

function formatGeminiError(err: unknown): string {
  const raw = err instanceof Error ? err.message : String(err);
  if (raw.includes('403') || raw.includes('PERMISSION_DENIED') || raw.includes('API_KEY_INVALID')) {
    return 'Gemini 4 Argon authentication failed. Please check or select a billing-enabled API key in the Settings > Secrets panel.';
  }
  if (raw.includes('429') || raw.includes('RESOURCE_EXHAUSTED')) {
    return 'Quota reached for Gemini 4 Argon. Upgrading to a paid tier increases quota—select a billing-enabled API key in Settings > Secrets.';
  }
  return `Gemini 4 Argon error: ${raw}`;
}

async function startServer() {
  const app = express();
  app.use(express.json());

  const server = http.createServer(app);
  const wss = new WebSocketServer({ server, path: '/ws' });

  wss.on('connection', (ws: WebSocket) => {
    clients.set(ws, { ws, roomCode: null, userId: null });

    ws.on('message', (data: Buffer) => {
      try {
        const msg = JSON.parse(data.toString());
        const meta = clients.get(ws);
        if (!meta) return;

        if (msg.type === 'room:join') {
          const roomCode = String(msg.roomCode || 'AMBR')
            .trim()
            .toUpperCase()
            .slice(0, 4);
          const userId = String(msg.userId || `user-${Date.now()}`);
          const displayName = String(msg.displayName || 'Guest').trim().slice(0, 24) || 'Guest';

          meta.roomCode = roomCode;
          meta.userId = userId;

          const room = getOrCreateRoom(roomCode);
          const existingIndex = Object.keys(room.participants).indexOf(userId);
          const toneIndex =
            existingIndex >= 0
              ? existingIndex
              : Object.keys(room.participants).length;

          room.participants[userId] = {
            userId,
            displayName,
            avatarTone: AVATAR_TONES[toneIndex % AVATAR_TONES.length],
            connected: true,
            joinedAt: room.participants[userId]?.joinedAt || Date.now(),
          };

          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'vote:cast') {
          const roomCode = meta.roomCode;
          const userId = meta.userId;
          if (!roomCode || !userId) return;

          const room = getOrCreateRoom(roomCode);
          const movieId = String(msg.movieId || '');
          const vote = msg.vote as VoteOption;
          if (!['yes', 'maybe', 'pass'].includes(vote)) return;

          if (!room.votes[movieId]) {
            room.votes[movieId] = {};
          }
          room.votes[movieId][userId] = vote;

          // Check if 2 or more users in the room have voted 'yes' on this movie
          const movieVotes = room.votes[movieId];
          const yesVoterIds = Object.keys(movieVotes).filter(
            (uid) => movieVotes[uid] === 'yes'
          );

          if (yesVoterIds.length >= 2) {
            const yesNames = yesVoterIds.map(
              (uid) => room.participants[uid]?.displayName || 'Partner'
            );
            const isNewMatch = room.matchedMovieId !== movieId;
            room.matchedMovieId = movieId;
            room.matchedByNames = yesNames;
            room.matchedAt = Date.now();

            if (isNewMatch) {
              broadcastToRoom(roomCode, {
                type: 'match:found',
                movieId,
                matchedByNames: yesNames,
                matchedAt: room.matchedAt,
              });
            }
          }

          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'match:clear') {
          const roomCode = meta.roomCode;
          if (!roomCode) return;
          const room = getOrCreateRoom(roomCode);
          room.matchedMovieId = null;
          room.matchedByNames = [];
          room.matchedAt = null;
          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'deck:update') {
          const roomCode = meta.roomCode;
          if (!roomCode) return;
          const room = getOrCreateRoom(roomCode);
          const movies = Array.isArray(msg.movies) ? (msg.movies as MovieItem[]) : [];
          if (movies.length === 0) return;

          room.watchlistName = String(msg.watchlistName || 'Custom Watchlist').slice(0, 60);
          room.deck = movies;
          room.votes = {};
          room.matchedMovieId = null;
          room.matchedByNames = [];
          room.matchedAt = null;
          room.tieBreaker = {
            status: 'idle',
            candidateIds: [],
            moodQuestion: '',
            moodOptions: [],
            moodAnswers: {},
          };

          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'votes:reset') {
          const roomCode = meta.roomCode;
          if (!roomCode) return;
          const room = getOrCreateRoom(roomCode);
          room.votes = {};
          room.matchedMovieId = null;
          room.matchedByNames = [];
          room.matchedAt = null;
          room.tieBreaker = {
            status: 'idle',
            candidateIds: [],
            moodQuestion: '',
            moodOptions: [],
            moodAnswers: {},
          };
          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'ping:send') {
          const roomCode = meta.roomCode;
          const senderId = meta.userId;
          if (!roomCode || !senderId) return;

          const room = getOrCreateRoom(roomCode);
          const senderName =
            room.participants[senderId]?.displayName || String(msg.senderName || 'Partner');
          const label = String(msg.label || 'Popcorn ready').slice(0, 40);
          const tone = (msg.tone as PingTone) || 'popcorn';

          const ping: HouseholdPing = {
            id: `ping-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
            senderId,
            senderName,
            label,
            tone,
            timestamp: Date.now(),
          };

          room.lastPing = ping;
          broadcastToRoom(roomCode, { type: 'ping:received', ping });
          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'tiebreaker:answer') {
          const roomCode = meta.roomCode;
          const userId = meta.userId;
          if (!roomCode || !userId) return;

          const room = getOrCreateRoom(roomCode);
          const answer = String(msg.answer || '').trim();
          if (!answer) return;

          room.tieBreaker.moodAnswers[userId] = answer;
          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        } else if (msg.type === 'tiebreaker:lock_winner') {
          const roomCode = meta.roomCode;
          if (!roomCode) return;
          const room = getOrCreateRoom(roomCode);
          const movieId = String(msg.movieId || '');
          const exists = room.deck.some((m) => m.id === movieId);
          if (!exists) return;

          const allNames = Object.values(room.participants)
            .filter((p) => p.connected)
            .map((p) => p.displayName);
          room.matchedMovieId = movieId;
          room.matchedByNames = allNames.length > 0 ? allNames : ['Tie-Breaker Consensus'];
          room.matchedAt = Date.now();

          broadcastToRoom(roomCode, {
            type: 'match:found',
            movieId,
            matchedByNames: room.matchedByNames,
            matchedAt: room.matchedAt,
          });
          broadcastToRoom(roomCode, { type: 'room:state', state: room });
        }
      } catch (err) {
        console.error('WebSocket message error:', err);
      }
    });

    ws.on('close', () => {
      const meta = clients.get(ws);
      if (meta && meta.roomCode && meta.userId) {
        const room = rooms.get(meta.roomCode);
        if (room && room.participants[meta.userId]) {
          // Check if the same userId has another active socket in this room
          let stillConnected = false;
          for (const [otherWs, otherMeta] of clients.entries()) {
            if (
              otherWs !== ws &&
              otherMeta.roomCode === meta.roomCode &&
              otherMeta.userId === meta.userId &&
              otherWs.readyState === WebSocket.OPEN
            ) {
              stillConnected = true;
              break;
            }
          }
          if (!stillConnected) {
            room.participants[meta.userId].connected = false;
            broadcastToRoom(meta.roomCode, { type: 'room:state', state: room });
          }
        }
      }
      clients.delete(ws);
    });
  });

  // Step 1 of Tie-Breaker: Inspect "Maybe" overlaps and ask 1 quick mood question via Gemini 4 Argon
  app.post('/api/rooms/:roomCode/tie-breaker/question', async (req, res) => {
    const roomCode = String(req.params.roomCode || 'AMBR').toUpperCase();
    const room = getOrCreateRoom(roomCode);
    const candidates = computeOverlapCandidates(room);

    const candidateSummary = candidates
      .map(
        (m) =>
          `- "${m.title}" (${m.runtimeLabel}, ${m.streamingService}, ${m.directorOrGenre}): ${m.synopsis}`
      )
      .join('\n');

    try {
      const ai = getGenAIClient();
      const response = await ai.models.generateContent({
        model: 'gemini-4-argon',
        contents: `You are helping a household pick tonight's movie from their "Maybe" overlap shortlist:\n${candidateSummary}\n\nGenerate ONE quick, punchy mood question (max 12 words, e.g., "Under 2 hours and intimate, or a sweeping slow-burn epic?") and 3 distinct, concise mood options (max 6 words each) that will split these specific films cleanly.`,
        config: {
          thinkingConfig: { thinkingLevel: ThinkingLevel.LOW },
          responseMimeType: 'application/json',
          responseSchema: {
            type: Type.OBJECT,
            properties: {
              moodQuestion: {
                type: Type.STRING,
                description: 'One concise mood question (under 12 words) contrasting the shortlist films.',
              },
              moodOptions: {
                type: Type.ARRAY,
                items: { type: Type.STRING },
                description: '3 concise clickable mood options (under 6 words each).',
              },
            },
            required: ['moodQuestion', 'moodOptions'],
          },
        },
      });

      const parsed = JSON.parse((response.text ?? '{}').trim());
      const moodQuestion =
        parsed.moodQuestion || 'Under 2 hours and intimate, or a sweeping atmospheric feature?';
      const moodOptions =
        Array.isArray(parsed.moodOptions) && parsed.moodOptions.length >= 2
          ? parsed.moodOptions.slice(0, 3)
          : [
              'Under 2 hours & intimate',
              'Gripping mystery or tension',
              'Sweeping cinematic immersion',
            ];

      room.tieBreaker = {
        status: 'question_ready',
        candidateIds: candidates.map((c) => c.id),
        moodQuestion,
        moodOptions,
        moodAnswers: {},
      };

      broadcastToRoom(roomCode, { type: 'room:state', state: room });
      res.json({ tieBreaker: room.tieBreaker });
    } catch (err) {
      const errorMessage = formatGeminiError(err);
      room.tieBreaker = {
        status: 'error',
        candidateIds: candidates.map((c) => c.id),
        moodQuestion: '',
        moodOptions: [],
        moodAnswers: {},
        errorMessage,
      };
      broadcastToRoom(roomCode, { type: 'room:state', state: room });
      res.status(500).json({ error: errorMessage });
    }
  });

  // Step 2 of Tie-Breaker: Resolve consensus winner using Gemini 4 Argon
  app.post('/api/rooms/:roomCode/tie-breaker/resolve', async (req, res) => {
    const roomCode = String(req.params.roomCode || 'AMBR').toUpperCase();
    const room = getOrCreateRoom(roomCode);

    const candidates =
      room.tieBreaker.candidateIds.length > 0
        ? room.deck.filter((m) => room.tieBreaker.candidateIds.includes(m.id))
        : computeOverlapCandidates(room);

    if (candidates.length === 0) {
      res.status(400).json({ error: 'No candidate titles available in deck.' });
      return;
    }

    // Collect mood answers from req.body or room state
    if (req.body?.userId && req.body?.moodAnswer) {
      room.tieBreaker.moodAnswers[String(req.body.userId)] = String(req.body.moodAnswer);
    }

    room.tieBreaker.status = 'resolving';
    room.tieBreaker.errorMessage = undefined;
    broadcastToRoom(roomCode, { type: 'room:state', state: room });

    const moodBreakdown = Object.entries(room.tieBreaker.moodAnswers)
      .map(([uid, ans]) => `${room.participants[uid]?.displayName || 'Viewer'}: "${ans}"`)
      .join('; ');

    const candidateDetails = candidates
      .map((m) => {
        const voteMap = room.votes[m.id] || {};
        const voteSummary = Object.entries(voteMap)
          .map(([uid, v]) => `${room.participants[uid]?.displayName || uid}=${v.toUpperCase()}`)
          .join(', ');
        return `- ID: "${m.id}" | Title: "${m.title}" | Runtime: ${m.runtimeLabel} | Service: ${m.streamingService} | Style: ${m.directorOrGenre} | Votes: [${voteSummary || 'Contender'}] | Synopsis: ${m.synopsis}`;
      })
      .join('\n');

    try {
      const ai = getGenAIClient();
      const response = await ai.models.generateContent({
        model: 'gemini-4-argon',
        contents: `You are the Streamwise Cinema Amber Tie-Breaker judge. Pick the single best consensus movie from these overlapping contenders:\n\n${candidateDetails}\n\nMood Question asked: "${room.tieBreaker.moodQuestion || 'What is tonight’s mood?'}"\nHousehold Mood Responses: ${moodBreakdown || 'Ready for the strongest consensus critical pick'}\n\nChoose exactly one winning movie ID from the list above, explain in 2 warm, perceptive sentences why it bridges everyone's votes and tonight's mood, and suggest a brief cinema pairing note (e.g. lighting or snack vibe).`,
        config: {
          thinkingConfig: { thinkingLevel: ThinkingLevel.MEDIUM },
          responseMimeType: 'application/json',
          responseSchema: {
            type: Type.OBJECT,
            properties: {
              winnerMovieId: {
                type: Type.STRING,
                description: 'The exact ID of the winning movie from the candidate list.',
              },
              winnerTitle: {
                type: Type.STRING,
                description: 'The title of the winning movie.',
              },
              reasoning: {
                type: Type.STRING,
                description: '2 concise sentences explaining why this film is the ideal consensus pick for tonight.',
              },
              pairingNote: {
                type: Type.STRING,
                description: 'A short atmospheric screening note (under 15 words).',
              },
            },
            required: ['winnerMovieId', 'winnerTitle', 'reasoning', 'pairingNote'],
          },
        },
      });

      const parsed = JSON.parse((response.text ?? '{}').trim());
      const matchedCandidate =
        candidates.find((c) => c.id === parsed.winnerMovieId) ||
        candidates.find(
          (c) => c.title.toLowerCase() === String(parsed.winnerTitle || '').toLowerCase()
        ) ||
        candidates[0];

      room.tieBreaker = {
        ...room.tieBreaker,
        status: 'resolved',
        winnerMovieId: matchedCandidate.id,
        winnerTitle: matchedCandidate.title,
        reasoning:
          parsed.reasoning ||
          `${matchedCandidate.title} balances tonight's runtime and tonal preference across your overlapping votes.`,
        pairingNote:
          parsed.pairingNote ||
          `Stream on ${matchedCandidate.streamingService} (${matchedCandidate.runtimeLabel}) with low amber lamps.`,
      };

      broadcastToRoom(roomCode, { type: 'room:state', state: room });
      res.json({ tieBreaker: room.tieBreaker });
    } catch (err) {
      const errorMessage = formatGeminiError(err);
      room.tieBreaker.status = 'error';
      room.tieBreaker.errorMessage = errorMessage;
      broadcastToRoom(roomCode, { type: 'room:state', state: room });
      res.status(500).json({ error: errorMessage });
    }
  });

  if (process.env.NODE_ENV !== 'production') {
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.join(__dirname, 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  server.listen(PORT, '0.0.0.0', () => {
    console.log(`Streamwise Night Picker server running on http://0.0.0.0:${PORT}`);
  });
}

startServer();
