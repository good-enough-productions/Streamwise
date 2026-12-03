import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Bell,
  Check,
  CheckCircle2,
  Clapperboard,
  Copy,
  Film,
  ListPlus,
  Play,
  RotateCcw,
  Sparkles,
  Users,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import {
  CINEMA_AMBER_WATCHLIST,
  HOUSEHOLD_PING_PRESETS,
  HouseholdPing,
  MovieItem,
  PingTone,
  RoomState,
  UNDER_TWO_HOURS_WATCHLIST,
  VoteOption,
  parseRawWatchlistInput,
} from './types';
import { soundEngine } from './utils/audio';

const SAMPLE_PASTE_TEXT = `Aftersun (102 min, MUBI)
Past Lives (106 min, Paramount+)
Anatomy of a Fall (152 min, Hulu)
The Holdovers (133 min, Peacock)
Dune: Part Two (166 min, Max)
Portrait of a Lady on Fire (122 min, Criterion Channel)
Decision to Leave (138 min, MUBI)
In the Mood for Love (98 min, Criterion Channel)`;

function getInitialRoomCode(): string {
  if (typeof window === 'undefined') return 'AMBR';
  const params = new URLSearchParams(window.location.search);
  const fromUrl = params.get('room');
  if (fromUrl && /^[A-Za-z0-9]{2,6}$/.test(fromUrl.trim())) {
    return fromUrl.trim().toUpperCase().slice(0, 4);
  }
  return 'AMBR';
}

function getInitialUserProfile(): { userId: string; displayName: string } {
  if (typeof window === 'undefined') {
    return { userId: 'seat-danny', displayName: 'Danny' };
  }
  const savedName = window.sessionStorage.getItem('streamwise_display_name');
  const savedId = window.sessionStorage.getItem('streamwise_user_id');
  if (savedName && savedId) {
    return { userId: savedId, displayName: savedName };
  }
  return { userId: 'seat-danny', displayName: 'Danny' };
}

export default function App() {
  const initialProfile = useMemo(() => getInitialUserProfile(), []);
  const [roomCode, setRoomCode] = useState<string>(getInitialRoomCode);
  const [userId, setUserId] = useState<string>(initialProfile.userId);
  const [displayName, setDisplayName] = useState<string>(initialProfile.displayName);

  // Room entry form controls
  const [draftRoomCode, setDraftRoomCode] = useState<string>(roomCode);
  const [draftDisplayName, setDraftDisplayName] = useState<string>(displayName);
  const [isRoomLobbyOpen, setIsRoomLobbyOpen] = useState<boolean>(false);

  // WebSocket & Room state
  const [wsConnected, setWsConnected] = useState<boolean>(false);
  const [roomState, setRoomState] = useState<RoomState>({
    roomCode,
    watchlistName: 'Cinema Amber Curated Collection',
    deck: CINEMA_AMBER_WATCHLIST,
    participants: {
      [initialProfile.userId]: {
        userId: initialProfile.userId,
        displayName: initialProfile.displayName,
        avatarTone: 'bg-amber-500/20 text-amber-300 border-amber-500/40',
        connected: true,
        joinedAt: Date.now(),
      },
    },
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
  });

  // UI & Audio state
  const [soundEnabled, setSoundEnabled] = useState<boolean>(true);
  const [activePingToast, setActivePingToast] = useState<HouseholdPing | null>(null);
  const [copiedLink, setCopiedLink] = useState<boolean>(false);
  const [activeSection, setActiveSection] = useState<'deck' | 'watchlist' | 'overlaps' | 'tiebreaker'>('deck');
  const [pasteInput, setPasteInput] = useState<string>(SAMPLE_PASTE_TEXT);
  const [customWatchlistTitle, setCustomWatchlistTitle] = useState<string>('Friday Night Shortlist');
  const [brokenImages, setBrokenImages] = useState<Record<string, boolean>>({});
  const [tieBreakerLoading, setTieBreakerLoading] = useState<boolean>(false);
  const [customMoodInput, setCustomMoodInput] = useState<string>('');
  const [deckFilter, setDeckFilter] = useState<'all' | 'unvoted' | 'contenders'>('all');

  const wsRef = useRef<WebSocket | null>(null);
  const soundEnabledRef = useRef<boolean>(soundEnabled);
  soundEnabledRef.current = soundEnabled;
  const lastSeenPingIdRef = useRef<string | null>(null);
  const lastSeenMatchAtRef = useRef<number | null>(null);

  // Persist user profile in sessionStorage
  useEffect(() => {
    if (typeof window !== 'undefined') {
      window.sessionStorage.setItem('streamwise_display_name', displayName);
      window.sessionStorage.setItem('streamwise_user_id', userId);
    }
  }, [displayName, userId]);

  // WebSocket lifecycle with automatic reconnection
  useEffect(() => {
    let isUnmounted = false;
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null;

    function connect() {
      if (isUnmounted) return;
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const wsUrl = `${protocol}//${window.location.host}/ws`;
      const socket = new WebSocket(wsUrl);
      wsRef.current = socket;

      socket.onopen = () => {
        if (isUnmounted) return;
        setWsConnected(true);
        socket.send(
          JSON.stringify({
            type: 'room:join',
            roomCode,
            userId,
            displayName,
          })
        );
      };

      socket.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data);
          if (data.type === 'room:state' && data.state) {
            const incomingState = data.state as RoomState;
            setRoomState(incomingState);

            if (
              incomingState.matchedMovieId &&
              incomingState.matchedAt &&
              incomingState.matchedAt !== lastSeenMatchAtRef.current
            ) {
              lastSeenMatchAtRef.current = incomingState.matchedAt;
              if (soundEnabledRef.current) {
                soundEngine.playMatchFanfare();
              }
            }
          } else if (data.type === 'ping:received' && data.ping) {
            const ping = data.ping as HouseholdPing;
            if (ping.id !== lastSeenPingIdRef.current) {
              lastSeenPingIdRef.current = ping.id;
              setActivePingToast(ping);
              if (soundEnabledRef.current) {
                soundEngine.playPingChime(ping.tone);
              }
            }
          } else if (data.type === 'match:found') {
            if (data.matchedAt && data.matchedAt !== lastSeenMatchAtRef.current) {
              lastSeenMatchAtRef.current = data.matchedAt;
              if (soundEnabledRef.current) {
                soundEngine.playMatchFanfare();
              }
            }
          }
        } catch (err) {
          console.error('Failed to parse socket payload:', err);
        }
      };

      socket.onclose = () => {
        if (isUnmounted) return;
        setWsConnected(false);
        reconnectTimer = setTimeout(connect, 1800);
      };
    }

    connect();

    return () => {
      isUnmounted = true;
      if (reconnectTimer) clearTimeout(reconnectTimer);
      if (wsRef.current) {
        wsRef.current.close();
      }
    };
  }, [roomCode, userId, displayName]);

  // Auto-hide ping toast after 4.5 seconds
  useEffect(() => {
    if (!activePingToast) return;
    const timer = setTimeout(() => {
      setActivePingToast(null);
    }, 4500);
    return () => clearTimeout(timer);
  }, [activePingToast]);

  const sendSocketMessage = (payload: Record<string, unknown>) => {
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify(payload));
    }
  };

  const handleJoinRoomSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanedCode = draftRoomCode.trim().toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 4) || 'AMBR';
    const cleanedName = draftDisplayName.trim().slice(0, 20) || 'Danny';
    const derivedUserId = `seat-${cleanedName.toLowerCase().replace(/[^a-z0-9]/g, '') || 'guest'}`;

    setRoomCode(cleanedCode);
    setDisplayName(cleanedName);
    setUserId(derivedUserId);
    setDraftRoomCode(cleanedCode);
    setDraftDisplayName(cleanedName);
    setIsRoomLobbyOpen(false);

    if (typeof window !== 'undefined') {
      const url = new URL(window.location.href);
      url.searchParams.set('room', cleanedCode);
      window.history.replaceState({}, '', url.toString());
    }
  };

  const handleQuickSeatSwitch = (seatName: string) => {
    const derivedId = `seat-${seatName.toLowerCase().replace(/[^a-z0-9]/g, '')}`;
    setDisplayName(seatName);
    setUserId(derivedId);
    setDraftDisplayName(seatName);
  };

  const handleVote = (movieId: string, vote: VoteOption) => {
    if (soundEnabled) {
      soundEngine.playVoteTap(vote);
    }
    // Optimistic local state update
    setRoomState((prev) => ({
      ...prev,
      votes: {
        ...prev.votes,
        [movieId]: {
          ...(prev.votes[movieId] || {}),
          [userId]: vote,
        },
      },
    }));
    sendSocketMessage({
      type: 'vote:cast',
      movieId,
      vote,
    });
  };

  const handleSendPing = (label: string, tone: PingTone) => {
    sendSocketMessage({
      type: 'ping:send',
      senderName: displayName,
      label,
      tone,
    });
  };

  const handleCopyRoomLink = () => {
    if (typeof window === 'undefined') return;
    const url = new URL(window.location.href);
    url.searchParams.set('room', roomCode);
    navigator.clipboard?.writeText(url.toString()).catch(() => {});
    setCopiedLink(true);
    setTimeout(() => setCopiedLink(false), 2200);
  };

  const handleLoadPresetWatchlist = (name: string, movies: MovieItem[]) => {
    sendSocketMessage({
      type: 'deck:update',
      watchlistName: name,
      movies,
    });
    setActiveSection('deck');
  };

  const handleApplyPastedWatchlist = (e: React.FormEvent) => {
    e.preventDefault();
    const parsedMovies = parseRawWatchlistInput(pasteInput);
    if (parsedMovies.length === 0) return;
    sendSocketMessage({
      type: 'deck:update',
      watchlistName: customWatchlistTitle.trim() || 'Custom Household Watchlist',
      movies: parsedMovies,
    });
    setActiveSection('deck');
  };

  const handleResetVotes = () => {
    sendSocketMessage({ type: 'votes:reset' });
  };

  const handleStartTieBreaker = async () => {
    setActiveSection('tiebreaker');
    setTieBreakerLoading(true);
    try {
      await fetch(`/api/rooms/${encodeURIComponent(roomCode)}/tie-breaker/question`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
      });
    } catch (err) {
      console.error('Tie-breaker question error:', err);
    } finally {
      setTieBreakerLoading(false);
    }
  };

  const handleSelectMoodOption = (option: string) => {
    sendSocketMessage({
      type: 'tiebreaker:answer',
      answer: option,
    });
  };

  const handleResolveTieBreaker = async (explicitMood?: string) => {
    setTieBreakerLoading(true);
    try {
      await fetch(`/api/rooms/${encodeURIComponent(roomCode)}/tie-breaker/resolve`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          userId,
          moodAnswer: explicitMood || roomState.tieBreaker.moodAnswers[userId] || undefined,
        }),
      });
    } catch (err) {
      console.error('Tie-breaker resolve error:', err);
    } finally {
      setTieBreakerLoading(false);
    }
  };

  const handleLockInTieBreakerWinner = (movieId: string) => {
    sendSocketMessage({
      type: 'tiebreaker:lock_winner',
      movieId,
    });
  };

  const participantsList = useMemo(
    () => Object.values(roomState.participants),
    [roomState.participants]
  );

  const matchedMovie = useMemo(
    () => roomState.deck.find((m) => m.id === roomState.matchedMovieId) || null,
    [roomState.deck, roomState.matchedMovieId]
  );

  // Compute Maybe / Yes overlaps
  const overlapStats = useMemo(() => {
    const yesMatches: MovieItem[] = [];
    const maybeOverlaps: MovieItem[] = [];
    const singleContenders: MovieItem[] = [];

    for (const movie of roomState.deck) {
      const movieVotes = roomState.votes[movie.id] || {};
      const entries = Object.values(movieVotes);
      const yesCount = entries.filter((v) => v === 'yes').length;
      const maybeCount = entries.filter((v) => v === 'maybe').length;
      const passCount = entries.filter((v) => v === 'pass').length;

      if (yesCount >= 2) {
        yesMatches.push(movie);
      } else if (passCount === 0 && yesCount + maybeCount >= 2) {
        maybeOverlaps.push(movie);
      } else if (passCount === 0 && yesCount + maybeCount === 1) {
        singleContenders.push(movie);
      }
    }

    return { yesMatches, maybeOverlaps, singleContenders };
  }, [roomState.deck, roomState.votes]);

  const filteredDeck = useMemo(() => {
    if (deckFilter === 'unvoted') {
      return roomState.deck.filter((m) => !roomState.votes[m.id]?.[userId]);
    }
    if (deckFilter === 'contenders') {
      return roomState.deck.filter((m) => {
        const movieVotes = roomState.votes[m.id] || {};
        const values = Object.values(movieVotes);
        return (
          values.some((v) => v === 'yes' || v === 'maybe') &&
          !values.some((v) => v === 'pass')
        );
      });
    }
    return roomState.deck;
  }, [roomState.deck, roomState.votes, deckFilter, userId]);

  const parsedPreviewCount = useMemo(
    () => parseRawWatchlistInput(pasteInput).length,
    [pasteInput]
  );

  const myVoteCount = useMemo(() => {
    return roomState.deck.filter((m) => Boolean(roomState.votes[m.id]?.[userId])).length;
  }, [roomState.deck, roomState.votes, userId]);

  return (
    <div className="min-h-screen bg-[#11100E] text-[#F5F2EB] flex flex-col">
      {/* 3-Zone Top Bar Contract */}
      <header className="flex items-center justify-between gap-8 px-6 lg:px-10 py-4 border-b border-stone-800/80 bg-[#151310]/95 sticky top-0 z-30 backdrop-blur-md">
        {/* Zone 1: Single text element wordmark */}
        <a
          href="#deck"
          onClick={(e) => {
            e.preventDefault();
            setActiveSection('deck');
          }}
          className="font-display text-xl font-semibold tracking-tight text-amber-100 whitespace-nowrap shrink-0"
        >
          Streamwise Night Picker
        </a>

        {/* Zone 2: 4 concise single-line text navigation links */}
        <nav className="hidden md:flex items-center gap-7 text-sm font-medium text-stone-400">
          <a
            href="#deck"
            onClick={(e) => {
              e.preventDefault();
              setActiveSection('deck');
            }}
            className={`hover:text-amber-200 transition-colors whitespace-nowrap shrink-0 py-1 ${
              activeSection === 'deck'
                ? 'text-amber-300 underline underline-offset-8 decoration-amber-500/80'
                : ''
            }`}
          >
            Screening Deck
          </a>
          <a
            href="#watchlist"
            onClick={(e) => {
              e.preventDefault();
              setActiveSection('watchlist');
            }}
            className={`hover:text-amber-200 transition-colors whitespace-nowrap shrink-0 py-1 ${
              activeSection === 'watchlist'
                ? 'text-amber-300 underline underline-offset-8 decoration-amber-500/80'
                : ''
            }`}
          >
            Watchlist Setup
          </a>
          <a
            href="#overlaps"
            onClick={(e) => {
              e.preventDefault();
              setActiveSection('overlaps');
            }}
            className={`hover:text-amber-200 transition-colors whitespace-nowrap shrink-0 py-1 ${
              activeSection === 'overlaps'
                ? 'text-amber-300 underline underline-offset-8 decoration-amber-500/80'
                : ''
            }`}
          >
            Overlap Ledger
          </a>
          <a
            href="#tiebreaker"
            onClick={(e) => {
              e.preventDefault();
              setActiveSection('tiebreaker');
            }}
            className={`hover:text-amber-200 transition-colors whitespace-nowrap shrink-0 py-1 ${
              activeSection === 'tiebreaker'
                ? 'text-amber-300 underline underline-offset-8 decoration-amber-500/80'
                : ''
            }`}
          >
            Tie-Breaker
          </a>
        </nav>

        {/* Zone 3: 1 primary action */}
        <div className="flex items-center shrink-0">
          <button
            type="button"
            onClick={handleCopyRoomLink}
            className="px-4 py-2 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-2 cursor-pointer"
          >
            {copiedLink ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
            <span>{copiedLink ? `Copied Room ${roomCode}` : `Share Room ${roomCode}`}</span>
          </button>
        </div>
      </header>

      {/* Lightweight 1-Tap Household Ping Bar */}
      <section
        aria-label="Household Ping Bar"
        className="border-b border-stone-800/70 bg-[#181613] px-6 lg:px-10 py-2.5"
      >
        <div className="max-w-[1360px] mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 overflow-x-auto py-0.5">
            <span className="text-xs font-medium text-stone-400 whitespace-nowrap shrink-0 flex items-center gap-1.5 mr-1">
              <Bell className="w-3.5 h-3.5 text-amber-400" />
              <span>Household Ping:</span>
            </span>
            {HOUSEHOLD_PING_PRESETS.map((preset) => (
              <button
                key={preset.tone}
                type="button"
                onClick={() => handleSendPing(preset.label, preset.tone)}
                title={preset.description}
                className="px-3 py-1.5 text-xs font-medium text-stone-200 bg-[#23201B] hover:bg-amber-500/20 hover:text-amber-200 border border-stone-700/80 hover:border-amber-500/50 rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                {preset.label}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setSoundEnabled((prev) => !prev)}
              className="px-2.5 py-1.5 text-xs font-medium text-stone-400 hover:text-stone-200 bg-[#211E1A] border border-stone-800 rounded-md transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
              title={soundEnabled ? 'Web Audio Chimes Active' : 'Web Audio Chimes Muted'}
            >
              {soundEnabled ? (
                <>
                  <Volume2 className="w-3.5 h-3.5 text-amber-400" />
                  <span>Chime Audio On</span>
                </>
              ) : (
                <>
                  <VolumeX className="w-3.5 h-3.5 text-stone-500" />
                  <span>Audio Muted</span>
                </>
              )}
            </button>
          </div>
        </div>
      </section>

      {/* Live Incoming Household Ping Toast Banner */}
      {activePingToast && (
        <div
          role="status"
          aria-live="polite"
          className="bg-amber-500/15 border-b border-amber-500/40 px-6 lg:px-10 py-3 transition-opacity duration-150"
        >
          <div className="max-w-[1360px] mx-auto flex items-center justify-between gap-4">
            <div className="flex items-center gap-3 text-sm text-amber-100">
              <Bell className="w-4 h-4 text-amber-400 shrink-0" />
              <p className="font-medium">
                <span className="font-semibold text-amber-300">{activePingToast.senderName}</span>
                <span> sent a household ping: </span>
                <span className="font-semibold text-white">“{activePingToast.label}”</span>
              </p>
              <span className="text-xs text-stone-400 font-mono-tabular">
                · {new Date(activePingToast.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
              </span>
            </div>
            <button
              type="button"
              onClick={() => setActivePingToast(null)}
              className="text-xs text-stone-400 hover:text-white p-1 cursor-pointer"
              aria-label="Dismiss ping notification"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* Main Content Container (1440px baseline) */}
      <main className="flex-1 max-w-[1360px] w-full mx-auto px-6 lg:px-10 py-8 space-y-8">
        {/* Room Code & Live Presence Bar */}
        <section className="bg-[#1A1815] border border-stone-800/90 rounded-xl p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-5">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-3 text-xs text-stone-400">
              <span>Room Code</span>
              <span className="font-mono-tabular text-sm font-semibold text-amber-300 tracking-wider">
                {roomState.roomCode}
              </span>
              <span aria-hidden="true">·</span>
              <span>Active Seat: {displayName}</span>
              <span aria-hidden="true">·</span>
              <span className="font-mono-tabular">
                {myVoteCount}/{roomState.deck.length} rated
              </span>
              <span aria-hidden="true">·</span>
              <span>{wsConnected ? 'Live Sync Connected' : 'Reconnecting...'}</span>
            </div>
            <h1 className="font-display text-2xl sm:text-3xl font-semibold text-[#F5F2EB] tracking-tight">
              {roomState.watchlistName}
            </h1>
          </div>

          {/* Live Presence Avatars & Seat Switcher */}
          <div className="flex flex-wrap items-center gap-4">
            <div className="flex items-center gap-2.5 pr-3 border-r border-stone-800">
              <span className="text-xs text-stone-400 mr-1">Connected:</span>
              {participantsList.map((person) => {
                const personVotedCount = roomState.deck.filter((m) =>
                  Boolean(roomState.votes[m.id]?.[person.userId])
                ).length;
                const isMe = person.userId === userId;
                return (
                  <button
                    key={person.userId}
                    type="button"
                    onClick={() => handleQuickSeatSwitch(person.displayName)}
                    title={`Switch active seat to ${person.displayName} (${personVotedCount}/${roomState.deck.length} voted)`}
                    className={`flex items-center gap-2 px-3 py-1.5 rounded-lg border text-xs transition-colors cursor-pointer whitespace-nowrap shrink-0 ${
                      isMe
                        ? 'bg-amber-500/20 border-amber-400 text-amber-100 font-semibold'
                        : 'bg-[#23201C] border-stone-700/80 text-stone-300 hover:border-stone-600'
                    }`}
                  >
                    <span className="w-5 h-5 rounded-full bg-amber-500/30 text-amber-200 flex items-center justify-center font-mono-tabular text-[11px] font-semibold">
                      {person.displayName.slice(0, 1).toUpperCase()}
                    </span>
                    <span>{person.displayName}</span>
                    <span className="text-stone-400 font-mono-tabular">
                      {personVotedCount}/{roomState.deck.length}
                    </span>
                  </button>
                );
              })}

              {/* Quick partner seat buttons so 1 or 2 people can test Danny & Bri immediately */}
              {!participantsList.some((p) => p.displayName.toLowerCase() === 'bri') && (
                <button
                  type="button"
                  onClick={() => handleQuickSeatSwitch('Bri')}
                  className="px-3 py-1.5 text-xs font-medium text-amber-300/90 hover:text-amber-200 bg-amber-500/10 hover:bg-amber-500/20 border border-amber-500/30 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                >
                  + Join as Bri
                </button>
              )}
              {!participantsList.some((p) => p.displayName.toLowerCase() === 'danny') && (
                <button
                  type="button"
                  onClick={() => handleQuickSeatSwitch('Danny')}
                  className="px-3 py-1.5 text-xs font-medium text-amber-300/90 hover:text-amber-200 bg-amber-500/10 hover:bg-amber-500/20 border border-amber-500/30 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                >
                  + Join as Danny
                </button>
              )}
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => {
                  setDraftRoomCode(roomCode);
                  setDraftDisplayName(displayName);
                  setIsRoomLobbyOpen((prev) => !prev);
                }}
                className="px-3.5 py-2 text-xs font-medium text-stone-200 bg-[#25221D] hover:bg-stone-800 border border-stone-700 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
              >
                <Users className="w-3.5 h-3.5 text-amber-400" />
                <span>Room & Name</span>
              </button>

              <button
                type="button"
                onClick={handleStartTieBreaker}
                className="px-4 py-2 text-xs font-semibold text-amber-100 bg-amber-600/30 hover:bg-amber-600/45 border border-amber-500/50 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
              >
                <Sparkles className="w-3.5 h-3.5 text-amber-300" />
                <span>Tie-Breaker ({overlapStats.maybeOverlaps.length || roomState.deck.length})</span>
              </button>
            </div>
          </div>
        </section>

        {/* Expandable Room Code & Display Name Entry Drawer */}
        {isRoomLobbyOpen && (
          <section className="bg-[#1D1A16] border border-amber-500/40 rounded-xl p-6">
            <div className="flex items-center justify-between mb-4">
              <div>
                <h2 className="font-display text-lg font-semibold text-amber-100">
                  Switch Screening Room or Display Name
                </h2>
                <p className="text-xs text-stone-400 mt-0.5">
                  Enter a 4-letter room code and your name (like Danny or Bri) to sync decks across devices in real time.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setIsRoomLobbyOpen(false)}
                className="text-stone-400 hover:text-white p-1 cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleJoinRoomSubmit} className="grid grid-cols-1 sm:grid-cols-3 gap-4 items-end">
              <div>
                <label className="block text-xs font-medium text-stone-300 mb-1.5">
                  4-Letter Room Code
                </label>
                <input
                  type="text"
                  maxLength={4}
                  value={draftRoomCode}
                  onChange={(e) => setDraftRoomCode(e.target.value.toUpperCase())}
                  placeholder="AMBR"
                  className="w-full px-3.5 py-2 text-sm font-mono-tabular uppercase bg-[#12100E] border border-stone-700 rounded-lg text-amber-200 focus:outline-none focus:border-amber-400"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-stone-300 mb-1.5">
                  Your Display Name
                </label>
                <div className="flex gap-2">
                  <input
                    type="text"
                    maxLength={20}
                    value={draftDisplayName}
                    onChange={(e) => setDraftDisplayName(e.target.value)}
                    placeholder="Danny or Bri"
                    className="w-full px-3.5 py-2 text-sm bg-[#12100E] border border-stone-700 rounded-lg text-stone-100 focus:outline-none focus:border-amber-400"
                  />
                  <button
                    type="button"
                    onClick={() => setDraftDisplayName('Danny')}
                    className="px-2.5 py-2 text-xs bg-[#26231E] hover:bg-stone-700 text-stone-300 rounded-lg whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Danny
                  </button>
                  <button
                    type="button"
                    onClick={() => setDraftDisplayName('Bri')}
                    className="px-2.5 py-2 text-xs bg-[#26231E] hover:bg-stone-700 text-stone-300 rounded-lg whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Bri
                  </button>
                </div>
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="submit"
                  className="w-full px-4 py-2 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Join Synchronized Room
                </button>
              </div>
            </form>
          </section>
        )}

        {/* Celebratory Synchronized "Match Found!" Banner */}
        {matchedMovie && (
          <section
            role="alert"
            className="bg-gradient-to-r from-amber-500/20 via-amber-500/15 to-[#1D1A16] border border-amber-400/70 rounded-xl p-6 shadow-lg"
          >
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-6">
              <div className="flex flex-col sm:flex-row sm:items-center gap-5">
                {matchedMovie.imageUrl && !brokenImages[matchedMovie.id] ? (
                  <img
                    src={matchedMovie.imageUrl}
                    alt={matchedMovie.title}
                    referrerPolicy="no-referrer"
                    onError={() =>
                      setBrokenImages((prev) => ({ ...prev, [matchedMovie.id]: true }))
                    }
                    className="w-full sm:w-44 h-28 object-cover rounded-lg border border-amber-400/40 shrink-0"
                  />
                ) : (
                  <div className="w-full sm:w-44 h-28 rounded-lg bg-[#25211B] border border-amber-400/40 flex items-center justify-center shrink-0">
                    <Film className="w-8 h-8 text-amber-400/70" />
                  </div>
                )}

                <div className="space-y-1.5">
                  <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-amber-300">
                    <CheckCircle2 className="w-4 h-4 text-amber-400" />
                    <span>Match Found! Unanimous Household Pick</span>
                    <span aria-hidden="true">·</span>
                    <span>Matched by {roomState.matchedByNames.join(' & ')}</span>
                  </div>
                  <h2 className="font-display text-2xl sm:text-3xl font-semibold text-white">
                    {matchedMovie.title}
                  </h2>
                  <div className="flex flex-wrap items-center gap-2 text-xs text-stone-300">
                    <span className="font-mono-tabular text-amber-300 font-medium">
                      {matchedMovie.runtimeLabel}
                    </span>
                    <span aria-hidden="true">·</span>
                    <span className="font-medium text-amber-200">
                      Stream on {matchedMovie.streamingService}
                    </span>
                    <span aria-hidden="true">·</span>
                    <span>{matchedMovie.year}</span>
                    <span aria-hidden="true">·</span>
                    <span>{matchedMovie.directorOrGenre}</span>
                  </div>
                  <p className="text-xs text-stone-300 max-w-2xl pt-0.5">
                    {matchedMovie.synopsis}
                  </p>
                </div>
              </div>

              <div className="flex flex-wrap sm:flex-nowrap items-center gap-3 shrink-0">
                <button
                  type="button"
                  onClick={() => handleSendPing('Ready to start', 'play')}
                  className="px-4 py-2.5 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-2 cursor-pointer"
                >
                  <Play className="w-3.5 h-3.5 fill-current" />
                  <span>Ping “Ready to Start”</span>
                </button>
                <button
                  type="button"
                  onClick={() => sendSocketMessage({ type: 'match:clear' })}
                  className="px-3.5 py-2.5 text-xs font-medium text-stone-300 hover:text-white bg-[#23201C] border border-stone-700 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Keep Browsing Deck
                </button>
              </div>
            </div>
          </section>
        )}

        {/* Section 1: Synchronized Screening Deck */}
        {activeSection === 'deck' && (
          <div className="space-y-6">
            {/* Deck Controls Toolbar */}
            <div className="flex flex-wrap items-center justify-between gap-4 pb-2 border-b border-stone-800/80">
              <div className="flex items-center gap-1 p-1 bg-[#1A1815] border border-stone-800 rounded-lg">
                <button
                  type="button"
                  onClick={() => setDeckFilter('all')}
                  className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    deckFilter === 'all'
                      ? 'bg-amber-500/20 text-amber-200 border border-amber-500/40'
                      : 'text-stone-400 hover:text-stone-200'
                  }`}
                >
                  All Titles ({roomState.deck.length})
                </button>
                <button
                  type="button"
                  onClick={() => setDeckFilter('unvoted')}
                  className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    deckFilter === 'unvoted'
                      ? 'bg-amber-500/20 text-amber-200 border border-amber-500/40'
                      : 'text-stone-400 hover:text-stone-200'
                  }`}
                >
                  Unvoted by {displayName} ({roomState.deck.length - myVoteCount})
                </button>
                <button
                  type="button"
                  onClick={() => setDeckFilter('contenders')}
                  className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    deckFilter === 'contenders'
                      ? 'bg-amber-500/20 text-amber-200 border border-amber-500/40'
                      : 'text-stone-400 hover:text-stone-200'
                  }`}
                >
                  Shared Contenders ({overlapStats.yesMatches.length + overlapStats.maybeOverlaps.length})
                </button>
              </div>

              <div className="flex items-center gap-2.5">
                <button
                  type="button"
                  onClick={() => setActiveSection('watchlist')}
                  className="px-3.5 py-1.5 text-xs font-medium text-stone-300 hover:text-amber-200 bg-[#1C1A17] border border-stone-800 hover:border-stone-700 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
                >
                  <ListPlus className="w-3.5 h-3.5 text-amber-400" />
                  <span>Paste or Load Watchlist</span>
                </button>
                <button
                  type="button"
                  onClick={handleResetVotes}
                  className="px-3 py-1.5 text-xs font-medium text-stone-400 hover:text-stone-200 bg-[#1C1A17] border border-stone-800 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Reset Votes</span>
                </button>
              </div>
            </div>

            {/* Movie Cards Grid */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              {filteredDeck.map((movie, index) => {
                const movieVotes = roomState.votes[movie.id] || {};
                const myVote = movieVotes[userId];
                const isMatched = roomState.matchedMovieId === movie.id;

                // All participant votes on this card
                const voteEntries = Object.entries(movieVotes);
                const yesVoters = voteEntries
                  .filter(([, v]) => v === 'yes')
                  .map(([uid]) => roomState.participants[uid]?.displayName || 'Viewer');
                const maybeVoters = voteEntries
                  .filter(([, v]) => v === 'maybe')
                  .map(([uid]) => roomState.participants[uid]?.displayName || 'Viewer');
                const passVoters = voteEntries
                  .filter(([, v]) => v === 'pass')
                  .map(([uid]) => roomState.participants[uid]?.displayName || 'Viewer');

                return (
                  <article
                    key={movie.id}
                    className={`bg-[#1A1815] rounded-xl overflow-hidden border transition-colors flex flex-col justify-between ${
                      isMatched
                        ? 'border-amber-400'
                        : myVote === 'yes'
                        ? 'border-amber-500/60'
                        : myVote === 'maybe'
                        ? 'border-stone-600'
                        : 'border-stone-800/90'
                    }`}
                  >
                    <div>
                      {/* Visual Film Still or Styled Cinema Amber Fallback Container */}
                      <div className="relative h-52 w-full bg-[#141210] overflow-hidden border-b border-stone-800/70">
                        {movie.imageUrl && !brokenImages[movie.id] ? (
                          <img
                            src={movie.imageUrl}
                            alt={`${movie.title} film still`}
                            referrerPolicy="no-referrer"
                            onError={() =>
                              setBrokenImages((prev) => ({ ...prev, [movie.id]: true }))
                            }
                            className="w-full h-full object-cover"
                          />
                        ) : (
                          <div className="w-full h-full flex flex-col justify-between p-6 bg-gradient-to-br from-[#231E17] via-[#181512] to-[#12100E]">
                            <div className="flex items-center justify-between text-xs text-amber-400/70 font-mono-tabular">
                              <span>35MM ARCHIVE REEL · {String(index + 1).padStart(2, '0')}</span>
                              <span>{movie.runtimeLabel}</span>
                            </div>
                            <div className="my-auto flex items-center gap-3">
                              <Clapperboard className="w-7 h-7 text-amber-500/50 shrink-0" />
                              <div>
                                <p className="font-display text-xl text-amber-100/90 font-medium">
                                  {movie.title}
                                </p>
                                <p className="text-xs text-stone-400">
                                  {movie.directorOrGenre}
                                </p>
                              </div>
                            </div>
                            <div className="text-[11px] text-stone-500 font-mono-tabular">
                              {movie.streamingService} · {movie.year}
                            </div>
                          </div>
                        )}
                        <div className="absolute inset-0 bg-gradient-to-t from-black/85 via-black/30 to-transparent pointer-events-none" />
                        <div className="absolute bottom-3 left-5 right-5 flex items-baseline justify-between gap-4">
                          <h3 className="font-display text-xl font-semibold text-white tracking-tight">
                            {String(index + 1).padStart(2, '0')}. {movie.title}
                          </h3>
                          <span className="font-mono-tabular text-xs font-medium text-amber-300 shrink-0">
                            {movie.runtimeLabel}
                          </span>
                        </div>
                      </div>

                      {/* Card Body with Zero-Pill Unboxed Metadata */}
                      <div className="p-5 space-y-3">
                        <div className="flex flex-wrap items-center gap-2 text-xs text-stone-400">
                          <span className="font-semibold text-amber-300">
                            {movie.streamingService}
                          </span>
                          <span aria-hidden="true">·</span>
                          <span className="font-mono-tabular">{movie.runtimeLabel}</span>
                          <span aria-hidden="true">·</span>
                          <span className="font-mono-tabular">{movie.year}</span>
                          <span aria-hidden="true">·</span>
                          <span>{movie.directorOrGenre}</span>
                        </div>

                        <p className="text-sm text-stone-300 leading-relaxed">
                          {movie.synopsis}
                        </p>

                        {/* Real-Time Room Vote Status Line (Unboxed Text) */}
                        <div className="pt-2 border-t border-stone-800/70 flex flex-wrap items-center gap-2 text-xs text-stone-400">
                          <span className="text-stone-500">Room Votes:</span>
                          {yesVoters.length === 0 &&
                            maybeVoters.length === 0 &&
                            passVoters.length === 0 && (
                              <span className="text-stone-500 italic">No votes cast yet</span>
                            )}
                          {yesVoters.length > 0 && (
                            <span className="text-amber-300 font-medium">
                              Yes: {yesVoters.join(', ')}
                            </span>
                          )}
                          {yesVoters.length > 0 && (maybeVoters.length > 0 || passVoters.length > 0) && (
                            <span aria-hidden="true">·</span>
                          )}
                          {maybeVoters.length > 0 && (
                            <span className="text-stone-200">
                              Maybe: {maybeVoters.join(', ')}
                            </span>
                          )}
                          {maybeVoters.length > 0 && passVoters.length > 0 && (
                            <span aria-hidden="true">·</span>
                          )}
                          {passVoters.length > 0 && (
                            <span className="text-stone-500">
                              Pass: {passVoters.join(', ')}
                            </span>
                          )}
                        </div>
                      </div>
                    </div>

                    {/* Interactive Vote Buttons: Yes / Maybe / Pass */}
                    <div className="px-5 pb-5 pt-1 grid grid-cols-3 gap-2.5">
                      <button
                        type="button"
                        onClick={() => handleVote(movie.id, 'yes')}
                        className={`py-2.5 px-4 rounded-lg text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer flex items-center justify-center gap-1.5 ${
                          myVote === 'yes'
                            ? 'bg-amber-400 text-stone-950 shadow-sm'
                            : 'bg-[#24211C] hover:bg-amber-500/20 text-stone-200 hover:text-amber-200 border border-stone-700/80'
                        }`}
                      >
                        <Check className="w-3.5 h-3.5" />
                        <span>Yes</span>
                      </button>

                      <button
                        type="button"
                        onClick={() => handleVote(movie.id, 'maybe')}
                        className={`py-2.5 px-4 rounded-lg text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer flex items-center justify-center gap-1.5 ${
                          myVote === 'maybe'
                            ? 'bg-stone-200 text-stone-950'
                            : 'bg-[#24211C] hover:bg-stone-700/70 text-stone-300 border border-stone-700/80'
                        }`}
                      >
                        <span>Maybe</span>
                      </button>

                      <button
                        type="button"
                        onClick={() => handleVote(movie.id, 'pass')}
                        className={`py-2.5 px-4 rounded-lg text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer flex items-center justify-center gap-1.5 ${
                          myVote === 'pass'
                            ? 'bg-stone-800 text-stone-400 border border-stone-600'
                            : 'bg-[#24211C] hover:bg-stone-800 text-stone-400 border border-stone-800'
                        }`}
                      >
                        <span>Pass</span>
                      </button>
                    </div>
                  </article>
                );
              })}
            </div>
          </div>
        )}

        {/* Section 2: Watchlist Setup (Paste 5-10 Titles or Load Sample Cinema Amber Watchlist) */}
        {activeSection === 'watchlist' && (
          <section className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
            <div className="lg:col-span-7 bg-[#1A1815] border border-stone-800 rounded-xl p-6 space-y-5">
              <div>
                <h2 className="font-display text-2xl font-semibold text-amber-100">
                  Paste Custom Movie or Show Shortlist
                </h2>
                <p className="text-sm text-stone-400 mt-1">
                  Paste 5–10 titles (one per line). Add runtime and streaming service in parentheses like{' '}
                  <span className="font-mono-tabular text-stone-300">Aftersun (102 min, MUBI)</span> or paste plain titles and we will tag them automatically.
                </p>
              </div>

              <form onSubmit={handleApplyPastedWatchlist} className="space-y-4">
                <div>
                  <label className="block text-xs font-medium text-stone-300 mb-1.5">
                    Watchlist Session Title
                  </label>
                  <input
                    type="text"
                    value={customWatchlistTitle}
                    onChange={(e) => setCustomWatchlistTitle(e.target.value)}
                    placeholder="Friday Night Shortlist"
                    className="w-full px-3.5 py-2 text-sm bg-[#12100E] border border-stone-700 rounded-lg text-stone-100 focus:outline-none focus:border-amber-400"
                  />
                </div>

                <div>
                  <div className="flex items-center justify-between text-xs text-stone-400 mb-1.5">
                    <label className="font-medium text-stone-300">
                      Movie / Show Titles (5–10 lines recommended)
                    </label>
                    <span className="font-mono-tabular text-amber-300">
                      {parsedPreviewCount} titles detected
                    </span>
                  </div>
                  <textarea
                    rows={8}
                    value={pasteInput}
                    onChange={(e) => setPasteInput(e.target.value)}
                    placeholder="Paste 5-10 titles here, one per line..."
                    className="w-full p-3.5 text-sm font-mono-tabular bg-[#12100E] border border-stone-700 rounded-lg text-stone-200 focus:outline-none focus:border-amber-400 leading-relaxed"
                  />
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
                  <button
                    type="button"
                    onClick={() => setPasteInput(SAMPLE_PASTE_TEXT)}
                    className="px-3.5 py-2 text-xs font-medium text-stone-300 hover:text-white bg-[#24211C] border border-stone-700 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Restore Sample Text
                  </button>

                  <button
                    type="submit"
                    className="px-5 py-2.5 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Sync {parsedPreviewCount} Titles to Room {roomCode}
                  </button>
                </div>
              </form>
            </div>

            <div className="lg:col-span-5 bg-[#1A1815] border border-stone-800 rounded-xl p-6 space-y-5">
              <div>
                <h3 className="font-display text-xl font-semibold text-amber-100">
                  Curated Cinema Amber Decks
                </h3>
                <p className="text-xs text-stone-400 mt-1">
                  Load a ready-to-vote deck with verified runtimes and streaming tags for everyone in Room {roomCode}.
                </p>
              </div>

              <div className="space-y-4">
                <div className="p-4 rounded-lg bg-[#141210] border border-stone-800 space-y-3">
                  <div className="flex items-baseline justify-between">
                    <h4 className="font-display text-base font-semibold text-white">
                      01. Cinema Amber Curated Collection
                    </h4>
                    <span className="font-mono-tabular text-xs text-amber-300">8 Titles</span>
                  </div>
                  <p className="text-xs text-stone-400 leading-relaxed">
                    Aftersun · Past Lives · Anatomy of a Fall · The Holdovers · Dune: Part Two · Portrait of a Lady on Fire · Decision to Leave · In the Mood for Love
                  </p>
                  <button
                    type="button"
                    onClick={() =>
                      handleLoadPresetWatchlist(
                        'Cinema Amber Curated Collection',
                        CINEMA_AMBER_WATCHLIST
                      )
                    }
                    className="w-full py-2 px-4 text-xs font-semibold text-amber-200 bg-amber-500/15 hover:bg-amber-500/25 border border-amber-500/40 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Load Cinema Amber Deck
                  </button>
                </div>

                <div className="p-4 rounded-lg bg-[#141210] border border-stone-800 space-y-3">
                  <div className="flex items-baseline justify-between">
                    <h4 className="font-display text-base font-semibold text-white">
                      02. Under-110-Minute Weeknight Gems
                    </h4>
                    <span className="font-mono-tabular text-xs text-amber-300">6 Titles</span>
                  </div>
                  <p className="text-xs text-stone-400 leading-relaxed">
                    Shiva Baby (78m) · Petite Maman (72m) · Before Sunset (80m) · Rye Lane (82m) · Aftersun (102m) · Past Lives (106m)
                  </p>
                  <button
                    type="button"
                    onClick={() =>
                      handleLoadPresetWatchlist(
                        'Under-110-Minute Weeknight Gems',
                        UNDER_TWO_HOURS_WATCHLIST
                      )
                    }
                    className="w-full py-2 px-4 text-xs font-semibold text-stone-200 bg-[#23201B] hover:bg-stone-800 border border-stone-700 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    Load Weeknight Express Deck
                  </button>
                </div>
              </div>
            </div>
          </section>
        )}

        {/* Section 3: Overlap Ledger */}
        {activeSection === 'overlaps' && (
          <section className="bg-[#1A1815] border border-stone-800 rounded-xl p-6 space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4 border-b border-stone-800 pb-4">
              <div>
                <h2 className="font-display text-2xl font-semibold text-amber-100">
                  Real-Time Household Overlap Ledger
                </h2>
                <p className="text-xs text-stone-400 mt-1">
                  Live comparison of every title in Room {roomCode} across connected viewers.
                </p>
              </div>
              <button
                type="button"
                onClick={handleStartTieBreaker}
                className="px-4 py-2 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-1.5 cursor-pointer"
              >
                <Sparkles className="w-3.5 h-3.5" />
                <span>Launch Gemini 4 Argon Tie-Breaker</span>
              </button>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-stone-800 text-xs text-stone-400">
                    <th className="py-3 pr-4 font-medium">Title</th>
                    <th className="py-3 px-4 font-medium">Service · Runtime</th>
                    {participantsList.map((p) => (
                      <th key={p.userId} className="py-3 px-4 font-medium">
                        {p.displayName}
                      </th>
                    ))}
                    <th className="py-3 pl-4 font-medium text-right">Consensus Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-800/60 text-sm">
                  {roomState.deck.map((movie) => {
                    const votesForMovie = roomState.votes[movie.id] || {};
                    const values = Object.values(votesForMovie);
                    const yesCount = values.filter((v) => v === 'yes').length;
                    const maybeCount = values.filter((v) => v === 'maybe').length;
                    const passCount = values.filter((v) => v === 'pass').length;

                    let statusText = 'Awaiting votes';
                    if (yesCount >= 2) statusText = 'Match Found (Double Yes)';
                    else if (passCount === 0 && yesCount + maybeCount >= 2)
                      statusText = 'Maybe Overlap Contender';
                    else if (passCount > 0) statusText = 'Vetoed / Passed';
                    else if (yesCount + maybeCount === 1) statusText = '1 Vote In';

                    return (
                      <tr key={movie.id} className="hover:bg-[#211E1A]/60">
                        <td className="py-3.5 pr-4 font-medium text-stone-100">
                          {movie.title}
                        </td>
                        <td className="py-3.5 px-4 text-xs text-stone-400 font-mono-tabular">
                          {movie.streamingService} · {movie.runtimeLabel}
                        </td>
                        {participantsList.map((p) => {
                          const v = votesForMovie[p.userId];
                          return (
                            <td key={p.userId} className="py-3.5 px-4 text-xs font-medium">
                              {v === 'yes' && <span className="text-amber-300">Yes</span>}
                              {v === 'maybe' && <span className="text-stone-200">Maybe</span>}
                              {v === 'pass' && <span className="text-stone-500">Pass</span>}
                              {!v && <span className="text-stone-600">—</span>}
                            </td>
                          );
                        })}
                        <td className="py-3.5 pl-4 text-xs text-right text-stone-300">
                          {statusText}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {/* Section 4: Gemini 4 Argon Tie-Breaker */}
        {activeSection === 'tiebreaker' && (
          <section className="bg-[#1A1815] border border-stone-800 rounded-xl p-6 lg:p-8 space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-stone-800 pb-5">
              <div>
                <div className="flex items-center gap-2 text-xs text-amber-300 font-medium mb-1">
                  <Sparkles className="w-4 h-4" />
                  <span>Powered by Gemini 4 Argon · Consensus Decision Engine</span>
                </div>
                <h2 className="font-display text-2xl sm:text-3xl font-semibold text-white">
                  Maybe-Overlap Tie-Breaker
                </h2>
                <p className="text-sm text-stone-400 mt-1">
                  Inspects your overlapping “Maybe” and “Yes” contenders, asks 1 quick mood question, and selects tonight’s consensus feature.
                </p>
              </div>

              <button
                type="button"
                onClick={handleStartTieBreaker}
                disabled={tieBreakerLoading}
                className="px-4 py-2.5 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 disabled:opacity-50 rounded-lg transition-colors whitespace-nowrap shrink-0 flex items-center gap-2 cursor-pointer"
              >
                <Sparkles className="w-3.5 h-3.5" />
                <span>
                  {tieBreakerLoading
                    ? 'Consulting Gemini 4 Argon...'
                    : roomState.tieBreaker.status === 'idle'
                    ? 'Generate Mood Question'
                    : 'Refresh Mood Question'}
                </span>
              </button>
            </div>

            {/* Error display if API key or quota issue occurs */}
            {roomState.tieBreaker.status === 'error' && roomState.tieBreaker.errorMessage && (
              <div className="p-4 rounded-lg bg-rose-950/40 border border-rose-500/40 text-xs text-rose-200 space-y-2">
                <p className="font-semibold text-rose-300">Could not complete Gemini 4 Argon request</p>
                <p>{roomState.tieBreaker.errorMessage}</p>
              </div>
            )}

            {/* Idle prompt */}
            {roomState.tieBreaker.status === 'idle' && !tieBreakerLoading && (
              <div className="py-8 text-center space-y-4">
                <p className="text-sm text-stone-300 max-w-lg mx-auto">
                  Ready to break the deadlock across your{' '}
                  <span className="text-amber-300 font-semibold">
                    {overlapStats.maybeOverlaps.length > 0
                      ? `${overlapStats.maybeOverlaps.length} overlapping Maybe titles`
                      : `${roomState.deck.length} screening contenders`}
                  </span>
                  . Click “Generate Mood Question” above to begin.
                </p>
              </div>
            )}

            {/* Question Ready / Resolving / Resolved Flow */}
            {(roomState.tieBreaker.status === 'question_ready' ||
              roomState.tieBreaker.status === 'resolving' ||
              roomState.tieBreaker.status === 'resolved') && (
              <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
                {/* Left Column: 1 Quick Mood Question + Household Answers */}
                <div className="lg:col-span-6 space-y-5">
                  <div className="space-y-2">
                    <span className="text-xs text-stone-400">
                      01. Quick Mood Check for {displayName}
                    </span>
                    <h3 className="font-display text-xl font-semibold text-amber-100">
                      {roomState.tieBreaker.moodQuestion}
                    </h3>
                  </div>

                  <div className="space-y-2.5">
                    {roomState.tieBreaker.moodOptions.map((option) => {
                      const isMyChoice = roomState.tieBreaker.moodAnswers[userId] === option;
                      const chosenBy = Object.entries(roomState.tieBreaker.moodAnswers)
                        .filter(([, ans]) => ans === option)
                        .map(([uid]) => roomState.participants[uid]?.displayName || 'Viewer');

                      return (
                        <button
                          key={option}
                          type="button"
                          onClick={() => handleSelectMoodOption(option)}
                          className={`w-full text-left p-3.5 rounded-lg border text-sm transition-colors flex items-center justify-between gap-4 cursor-pointer ${
                            isMyChoice
                              ? 'bg-amber-500/20 border-amber-400 text-amber-100 font-semibold'
                              : 'bg-[#141210] hover:bg-[#221F1A] border-stone-800 text-stone-200'
                          }`}
                        >
                          <span>{option}</span>
                          {chosenBy.length > 0 && (
                            <span className="text-xs text-amber-300 shrink-0">
                              {chosenBy.join(' & ')}
                            </span>
                          )}
                        </button>
                      );
                    })}
                  </div>

                  {/* Custom mood answer option */}
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={customMoodInput}
                      onChange={(e) => setCustomMoodInput(e.target.value)}
                      placeholder="Or type a custom mood (e.g., Cozy 70s winter atmosphere)..."
                      className="flex-1 px-3.5 py-2 text-xs bg-[#12100E] border border-stone-700 rounded-lg text-stone-200 focus:outline-none focus:border-amber-400"
                    />
                    <button
                      type="button"
                      onClick={() => {
                        if (!customMoodInput.trim()) return;
                        handleSelectMoodOption(customMoodInput.trim());
                        setCustomMoodInput('');
                      }}
                      className="px-3.5 py-2 text-xs font-medium text-stone-200 bg-[#25221D] hover:bg-stone-800 border border-stone-700 rounded-lg whitespace-nowrap shrink-0 cursor-pointer"
                    >
                      Set Mood
                    </button>
                  </div>

                  <div className="pt-2">
                    <button
                      type="button"
                      onClick={() => handleResolveTieBreaker()}
                      disabled={tieBreakerLoading || roomState.tieBreaker.status === 'resolving'}
                      className="w-full py-3 px-5 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 disabled:opacity-50 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer flex items-center justify-center gap-2"
                    >
                      <Sparkles className="w-4 h-4" />
                      <span>
                        {roomState.tieBreaker.status === 'resolving' || tieBreakerLoading
                          ? 'Gemini 4 Argon Picking Consensus Winner...'
                          : 'Pick Consensus Movie with Gemini 4 Argon'}
                      </span>
                    </button>
                  </div>
                </div>

                {/* Right Column: Shortlist Candidates & Consensus Verdict */}
                <div className="lg:col-span-6 space-y-5">
                  {roomState.tieBreaker.status === 'resolved' &&
                  roomState.tieBreaker.winnerTitle ? (
                    <div className="p-6 rounded-xl bg-gradient-to-br from-amber-500/20 via-[#1F1C17] to-[#141210] border border-amber-400/60 space-y-4">
                      <div className="text-xs font-semibold text-amber-300">
                        02. Gemini 4 Argon Consensus Pick
                      </div>
                      <h4 className="font-display text-2xl sm:text-3xl font-semibold text-white">
                        {roomState.tieBreaker.winnerTitle}
                      </h4>
                      <p className="text-sm text-stone-200 leading-relaxed">
                        {roomState.tieBreaker.reasoning}
                      </p>
                      {roomState.tieBreaker.pairingNote && (
                        <p className="text-xs text-amber-200/90 pt-2 border-t border-amber-500/20">
                          Screening Note: {roomState.tieBreaker.pairingNote}
                        </p>
                      )}
                      {roomState.tieBreaker.winnerMovieId && (
                        <div className="pt-2">
                          <button
                            type="button"
                            onClick={() =>
                              handleLockInTieBreakerWinner(roomState.tieBreaker.winnerMovieId!)
                            }
                            className="px-4 py-2.5 text-xs font-semibold text-stone-950 bg-amber-400 hover:bg-amber-300 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
                          >
                            Lock In as Tonight’s Match for All Screens
                          </button>
                        </div>
                      )}
                    </div>
                  ) : (
                    <div className="p-5 rounded-xl bg-[#141210] border border-stone-800 space-y-3">
                      <div className="text-xs font-medium text-stone-400">
                        Overlapping Contenders Under Evaluation
                      </div>
                      <ul className="divide-y divide-stone-800/70 text-sm">
                        {roomState.deck
                          .filter((m) => roomState.tieBreaker.candidateIds.includes(m.id))
                          .map((m) => (
                            <li key={m.id} className="py-2.5 flex items-center justify-between gap-4">
                              <span className="font-medium text-stone-200">{m.title}</span>
                              <span className="text-xs text-stone-400 font-mono-tabular">
                                {m.runtimeLabel} · {m.streamingService}
                              </span>
                            </li>
                          ))}
                      </ul>
                    </div>
                  )}
                </div>
              </div>
            )}
          </section>
        )}
      </main>

      {/* Quiet Editorial Footer */}
      <footer className="border-t border-stone-800/70 px-6 lg:px-10 py-5 text-xs text-stone-500">
        <div className="max-w-[1360px] mx-auto flex flex-col sm:flex-row items-center justify-between gap-4">
          <span>Streamwise Night Picker · Synchronized Household Screening Deck</span>
          <div className="flex items-center gap-4">
            <button
              type="button"
              onClick={() => setActiveSection('deck')}
              className="hover:text-stone-300 transition-colors cursor-pointer"
            >
              Screening Deck
            </button>
            <span aria-hidden="true">·</span>
            <button
              type="button"
              onClick={() => setActiveSection('watchlist')}
              className="hover:text-stone-300 transition-colors cursor-pointer"
            >
              Watchlist Setup
            </button>
            <span aria-hidden="true">·</span>
            <button
              type="button"
              onClick={() => setActiveSection('tiebreaker')}
              className="hover:text-stone-300 transition-colors cursor-pointer"
            >
              Gemini 4 Argon Tie-Breaker
            </button>
          </div>
        </div>
      </footer>
    </div>
  );
}
