export type VoteOption = 'yes' | 'maybe' | 'pass';

export type PingTone = 'popcorn' | 'five_mins' | 'pause' | 'drinks' | 'play';

export interface MovieItem {
  id: string;
  title: string;
  runtimeMinutes: number;
  runtimeLabel: string;
  streamingService: string;
  year: number;
  directorOrGenre: string;
  synopsis: string;
  imageUrl?: string;
}

export interface RoomParticipant {
  userId: string;
  displayName: string;
  avatarTone: string;
  connected: boolean;
  joinedAt: number;
}

export interface HouseholdPing {
  id: string;
  senderId: string;
  senderName: string;
  label: string;
  tone: PingTone;
  timestamp: number;
}

export interface TieBreakerSession {
  status: 'idle' | 'question_ready' | 'resolving' | 'resolved' | 'error';
  candidateIds: string[];
  moodQuestion: string;
  moodOptions: string[];
  moodAnswers: Record<string, string>;
  winnerMovieId?: string;
  winnerTitle?: string;
  reasoning?: string;
  pairingNote?: string;
  errorMessage?: string;
}

export interface RoomState {
  roomCode: string;
  watchlistName: string;
  deck: MovieItem[];
  participants: Record<string, RoomParticipant>;
  votes: Record<string, Record<string, VoteOption>>;
  matchedMovieId: string | null;
  matchedByNames: string[];
  matchedAt: number | null;
  lastPing: HouseholdPing | null;
  tieBreaker: TieBreakerSession;
}

export const HOUSEHOLD_PING_PRESETS: Array<{
  label: string;
  tone: PingTone;
  description: string;
}> = [
  { label: 'Popcorn ready', tone: 'popcorn', description: 'Warm double-bell kitchen chime' },
  { label: '5 mins', tone: 'five_mins', description: 'Gentle countdown marimba pulse' },
  { label: 'Pause!', tone: 'pause', description: 'Crisp projection-room stop cue' },
  { label: 'Drinks poured', tone: 'drinks', description: 'Soft lounge glass harmonic' },
  { label: 'Ready to start', tone: 'play', description: 'Cinema curtain-up triad' },
];

export const CINEMA_AMBER_WATCHLIST: MovieItem[] = [
  {
    id: 'amber-aftersun',
    title: 'Aftersun',
    runtimeMinutes: 102,
    runtimeLabel: '102 min',
    streamingService: 'MUBI',
    year: 2022,
    directorOrGenre: 'Charlotte Wells · Intimate Drama',
    synopsis: 'Sophie reflects on the shared joy and private melancholy of a fading holiday she took with her father twenty years earlier.',
    imageUrl: '/src/assets/images/cinema_aftersun_still_1796014547709.jpg',
  },
  {
    id: 'amber-past-lives',
    title: 'Past Lives',
    runtimeMinutes: 106,
    runtimeLabel: '106 min',
    streamingService: 'Paramount+',
    year: 2023,
    directorOrGenre: 'Celine Song · Romantic Drama',
    synopsis: 'Nora and Hae Sung, two deeply connected childhood friends, are wrested apart after Nora’s family emigrates from South Korea and reunite for one fateful week.',
    imageUrl: '/src/assets/images/cinema_past_lives_still_1796014549526.jpg',
  },
  {
    id: 'amber-anatomy-of-a-fall',
    title: 'Anatomy of a Fall',
    runtimeMinutes: 152,
    runtimeLabel: '152 min',
    streamingService: 'Hulu',
    year: 2023,
    directorOrGenre: 'Justine Triet · Alpine Courtroom Thriller',
    synopsis: 'A writer tries to prove her innocence after her husband’s mysterious fall from their secluded snowbound chalet in the French Alps.',
    imageUrl: '/src/assets/images/cinema_anatomy_fall_still_1796014550338.jpg',
  },
  {
    id: 'amber-the-holdovers',
    title: 'The Holdovers',
    runtimeMinutes: 133,
    runtimeLabel: '133 min',
    streamingService: 'Peacock',
    year: 2023,
    directorOrGenre: 'Alexander Payne · 1970s Comedy-Drama',
    synopsis: 'A cranky history teacher at a New England prep school is forced to remain on campus over winter break with a sharp-witted student and grieving head cook.',
    imageUrl: '/src/assets/images/cinema_holdovers_still_1796014551390.jpg',
  },
  {
    id: 'amber-dune-part-two',
    title: 'Dune: Part Two',
    runtimeMinutes: 166,
    runtimeLabel: '166 min',
    streamingService: 'Max',
    year: 2024,
    directorOrGenre: 'Denis Villeneuve · Epic Sci-Fi',
    synopsis: 'Paul Atreides unites with Chani and the Fremen while on a warpath of revenge against the conspirators who destroyed his family across the desert of Arrakis.',
    imageUrl: '/src/assets/images/cinema_dune_still_1796014551747.jpg',
  },
  {
    id: 'amber-portrait-lady-fire',
    title: 'Portrait of a Lady on Fire',
    runtimeMinutes: 122,
    runtimeLabel: '122 min',
    streamingService: 'Criterion Channel',
    year: 2019,
    directorOrGenre: 'Céline Sciamma · Period Romance',
    synopsis: 'On an isolated island in Brittany at the end of the eighteenth century, a female painter is obliged to paint a wedding portrait of a young woman in secret.',
  },
  {
    id: 'amber-decision-to-leave',
    title: 'Decision to Leave',
    runtimeMinutes: 138,
    runtimeLabel: '138 min',
    streamingService: 'MUBI',
    year: 2022,
    directorOrGenre: 'Park Chan-wook · Neo-Noir Mystery',
    synopsis: 'A detective investigating a man’s death in the mountains meets the dead man’s mysterious wife in the course of his dogged sleuthing.',
  },
  {
    id: 'amber-in-the-mood-for-love',
    title: 'In the Mood for Love',
    runtimeMinutes: 98,
    runtimeLabel: '98 min',
    streamingService: 'Criterion Channel',
    year: 2000,
    directorOrGenre: 'Wong Kar-wai · Lush Melodrama',
    synopsis: 'Two neighbors in 1962 Hong Kong form an intimate bond after both suspect their spouses of extramarital activities.',
  },
];

export const UNDER_TWO_HOURS_WATCHLIST: MovieItem[] = [
  {
    id: 'short-shiva-baby',
    title: 'Shiva Baby',
    runtimeMinutes: 78,
    runtimeLabel: '78 min',
    streamingService: 'Max',
    year: 2020,
    directorOrGenre: 'Emma Seligman · Comedy-Thriller',
    synopsis: 'At a Jewish funeral service with her parents, a college student runs into her secret sugar daddy and her sharp ex-girlfriend.',
  },
  {
    id: 'short-petite-maman',
    title: 'Petite Maman',
    runtimeMinutes: 72,
    runtimeLabel: '72 min',
    streamingService: 'Hulu',
    year: 2021,
    directorOrGenre: 'Céline Sciamma · Magical Realism',
    synopsis: 'Eight-year-old Nelly helps her parents clean out her mother’s childhood home and meets a girl her own age in the autumn woods.',
  },
  {
    id: 'short-aftersun',
    title: 'Aftersun',
    runtimeMinutes: 102,
    runtimeLabel: '102 min',
    streamingService: 'MUBI',
    year: 2022,
    directorOrGenre: 'Charlotte Wells · Intimate Drama',
    synopsis: 'Sophie reflects on the shared joy and private melancholy of a fading holiday she took with her father twenty years earlier.',
    imageUrl: '/src/assets/images/cinema_aftersun_still_1796014547709.jpg',
  },
  {
    id: 'short-past-lives',
    title: 'Past Lives',
    runtimeMinutes: 106,
    runtimeLabel: '106 min',
    streamingService: 'Paramount+',
    year: 2023,
    directorOrGenre: 'Celine Song · Romantic Drama',
    synopsis: 'Two deeply connected childhood friends reunite in New York for one fateful week as they confront notions of destiny and love.',
    imageUrl: '/src/assets/images/cinema_past_lives_still_1796014549526.jpg',
  },
  {
    id: 'short-before-sunset',
    title: 'Before Sunset',
    runtimeMinutes: 80,
    runtimeLabel: '80 min',
    streamingService: 'Criterion Channel',
    year: 2004,
    directorOrGenre: 'Richard Linklater · Real-Time Romance',
    synopsis: 'Nine years after Jesse and Celine first met on a train to Vienna, they encounter each other again during a golden afternoon in Paris.',
  },
  {
    id: 'short-rye-lane',
    title: 'Rye Lane',
    runtimeMinutes: 82,
    runtimeLabel: '82 min',
    streamingService: 'Hulu',
    year: 2023,
    directorOrGenre: 'Raine Allen-Miller · South London Rom-Com',
    synopsis: 'Two twenty-somethings both reeling from bad breakups connect over an eventful afternoon walking through South London.',
  },
];

const KNOWN_CATALOG_LOOKUP: Record<
  string,
  { runtimeMinutes: number; streamingService: string; year: number; directorOrGenre: string; synopsis: string; imageUrl?: string }
> = {
  aftersun: {
    runtimeMinutes: 102,
    streamingService: 'MUBI',
    year: 2022,
    directorOrGenre: 'Charlotte Wells · Intimate Drama',
    synopsis: 'Sophie reflects on a fading Turkish resort holiday she took with her father twenty years earlier.',
    imageUrl: '/src/assets/images/cinema_aftersun_still_1796014547709.jpg',
  },
  'past lives': {
    runtimeMinutes: 106,
    streamingService: 'Paramount+',
    year: 2023,
    directorOrGenre: 'Celine Song · Romantic Drama',
    synopsis: 'Childhood friends Nora and Hae Sung reunite in New York after two decades apart.',
    imageUrl: '/src/assets/images/cinema_past_lives_still_1796014549526.jpg',
  },
  'anatomy of a fall': {
    runtimeMinutes: 152,
    streamingService: 'Hulu',
    year: 2023,
    directorOrGenre: 'Justine Triet · Courtroom Thriller',
    synopsis: 'A writer stands trial after her husband’s mysterious death at their snowbound alpine chalet.',
    imageUrl: '/src/assets/images/cinema_anatomy_fall_still_1796014550338.jpg',
  },
  'the holdovers': {
    runtimeMinutes: 133,
    streamingService: 'Peacock',
    year: 2023,
    directorOrGenre: 'Alexander Payne · 1970s Comedy-Drama',
    synopsis: 'Three unlikely souls form a holiday bond during a snowy 1970 New England boarding school break.',
    imageUrl: '/src/assets/images/cinema_holdovers_still_1796014551390.jpg',
  },
  'dune: part two': {
    runtimeMinutes: 166,
    streamingService: 'Max',
    year: 2024,
    directorOrGenre: 'Denis Villeneuve · Epic Sci-Fi',
    synopsis: 'Paul Atreides unites with the Fremen across the desert expanses of Arrakis.',
    imageUrl: '/src/assets/images/cinema_dune_still_1796014551747.jpg',
  },
};

const DEFAULT_SERVICES = ['MUBI', 'Criterion Channel', 'Max', 'Hulu', 'Apple TV+', 'Netflix', 'Peacock', 'Paramount+'];

/**
 * Parses a multi-line pasted list of 5-10 movie/show titles into structured MovieItems.
 * Supports lines like:
 * - "Aftersun (102 min, MUBI)"
 * - "The Bear | 32 min | Hulu"
 * - "Challengers - 131m - Prime Video"
 * - "Drive My Car"
 */
export function parseRawWatchlistInput(rawText: string): MovieItem[] {
  const lines = rawText
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length > 0);

  return lines.slice(0, 12).map((rawLine, index) => {
    // Strip leading bullets or numbering like "1. " or "- "
    const cleaned = rawLine.replace(/^(\d+[.)]\s*|[-*•]\s*)/, '').trim();

    // Check for explicit runtime like "118 min", "118m", "1h 58m", "2h"
    let runtimeMinutes = 0;
    const hmMatch = cleaned.match(/(\d+)\s*h(?:r|ours?)?\s*(\d+)?\s*m?(?:in)?/i);
    const minMatch = cleaned.match(/(\d{2,3})\s*(?:min|mins|minutes|m)\b/i);

    if (minMatch) {
      runtimeMinutes = parseInt(minMatch[1], 10);
    } else if (hmMatch) {
      const hours = parseInt(hmMatch[1], 10);
      const mins = hmMatch[2] ? parseInt(hmMatch[2], 10) : 0;
      if (hours <= 5) {
        runtimeMinutes = hours * 60 + mins;
      }
    }

    // Detect streaming service if mentioned
    const knownServices = [
      'MUBI',
      'Criterion Channel',
      'Criterion',
      'Max',
      'HBO Max',
      'Hulu',
      'Netflix',
      'Apple TV+',
      'Apple TV',
      'Peacock',
      'Paramount+',
      'Prime Video',
      'Disney+',
      'Kanopy',
    ];
    let detectedService = '';
    for (const service of knownServices) {
      const regex = new RegExp(`\\b${service.replace('+', '\\+')}\\b`, 'i');
      if (regex.test(cleaned)) {
        detectedService = service === 'Criterion' ? 'Criterion Channel' : service === 'HBO Max' ? 'Max' : service;
        break;
      }
    }

    // Extract clean title before parentheses, pipe, or dash separator
    let title = cleaned
      .replace(/\([^)]*\)/g, '')
      .split(/\s+[|·—–-]\s+/)[0]
      .trim();

    if (!title) {
      title = cleaned;
    }

    const lookup = KNOWN_CATALOG_LOOKUP[title.toLowerCase()];
    const finalRuntime = runtimeMinutes || lookup?.runtimeMinutes || 96 + ((index * 17) % 52);
    const finalService = detectedService || lookup?.streamingService || DEFAULT_SERVICES[index % DEFAULT_SERVICES.length];
    const finalYear = lookup?.year || 2021 + (index % 5);
    const finalGenre = lookup?.directorOrGenre || (finalRuntime >= 135 ? 'Epic Feature · Widescreen' : 'Curated Screening · Feature');
    const finalSynopsis =
      lookup?.synopsis ||
      `Added to tonight’s synchronized screening deck (${finalRuntime} min runtime on ${finalService}).`;

    return {
      id: `custom-${index}-${title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`,
      title,
      runtimeMinutes: finalRuntime,
      runtimeLabel: `${finalRuntime} min`,
      streamingService: finalService,
      year: finalYear,
      directorOrGenre: finalGenre,
      synopsis: finalSynopsis,
      imageUrl: lookup?.imageUrl,
    };
  });
}
