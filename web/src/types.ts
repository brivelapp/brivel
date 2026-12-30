// Forma del JSON de TodayScreen (shared/.../app/Screens.kt y Planner.kt): solo los campos que pinta la web
export type Tone = "OK" | "CAUTION" | "REST"
export interface Readiness { sleep: number; energy: number; soreness: number }
export interface Reason { text: string; evidence: string | null }
export interface Step { name: string; reps: number; minutes: number; intensityZone: string; target: string | null; meters: number | null; detail: string | null; lengthText: string }
export interface PlanItem { sport: string; title: string; hint: string; durationMin: number; steps: Step[]; exercises: string[]; notes: string | null; chosen: boolean; slot: string
  alternatives: PlanItem[]; movedFrom: string | null; target: string | null; targetNote: string | null; testKind: string | null
  doneMin: number | null; doneDetail: string | null; doneId: string | null; doneNote: string | null }
export interface DayView { date: string; isToday: boolean; isPast: boolean; items: PlanItem[]; note: string | null; reasons: Reason[]; adjustments: Reason[]; doneSports: string[] }
export interface WeekDot { letter: string; date: string; isToday: boolean; planned: boolean; done: boolean }
export interface TodayScreen {
  dateLabel: string; goalLine: string | null; stateTitle: string; stateDetail: Reason[]; tone: Tone; day: DayView; why: Reason[]
  figures: { label: string; value: string; note: string; spoken: string }[]; briefs: Record<string, string>
  meetsWho: boolean; weekMinutes: number; weekTarget: number; weekDone: number; strengthDays: number; weekDots: WeekDot[]; warnings: string[]; info: string[]
  askReadiness: boolean; readinessNote: string; readinessAnswers: Readiness | null; goalFinished: boolean; garminNote: string | null
  noPlan: boolean; strengthDone: number; strengthLine: string; nextRoutine: string | null
  outside: DoneActivity[]
  rateRun: { id: string; question: string; detail: string; note: string; source: string | null } | null
}
// Sesión de fuerza serie a serie (Workout.kt) y figura de su movimiento (Figures.kt); reps son segundos si timed
export interface LoggedSet { set: number; weightKg: number | null; reps: number; rir: number | null; kind: string | null }
export interface StrengthExercise { name: string; pattern: string; sets: number; repsLow: number; repsHigh: number; timed: boolean
  restSeconds: number; rir: number | null; suggestion: string | null; weightKg: number | null; previous: LoggedSet[]; done: LoggedSet[]
  original: string | null; superset: string | null; barbell: boolean }
export interface ExerciseCard { name: string; pattern: string; patternLabel: string; equipment: string[]; timed: boolean
  cues: string[]; cueSource: string; zone: string; muscles: string[]; description: string }
export interface StrengthScreen { date: string; title: string; exercises: StrengthExercise[]; other: string[]; notes: string | null; free: boolean }
export interface CustomExercise { name: string; pattern: string; timed: boolean }
export interface RoutineExercise { name: string; sets: number; low: number; high: number; linked: boolean }
// Entrenar (Training.kt): entreno libre de hoy, la serie que toca y el historial de un ejercicio
export interface FreeWorkout { date: string; name: string; exercises: RoutineExercise[]; rir: number }
export interface NextSet { exercise: number; set: number }
/** El descanso entre series en el núcleo (Rest.kt): `endsAt` en ms desde 1970, `seconds` lo que duraba al empezar. */
export interface RestState { date: string; exercise: string; set: number; endsAt: number; seconds: number }
export interface MyExercise { name: string; last: string }
// El plan entero, semana a semana (PlanOverview.kt)
export interface PlanWeek { monday: string; title: string; phase: string | null; minutes: number; sessions: number; strengthDays: number
  key: string | null; isCurrent: boolean; race: string | null; time: string }
export interface PlanOverview { title: string; subtitle: string; weeks: PlanWeek[] }
// Sesiones propias de resistencia (OwnSessions.kt)
export interface OwnStep { name: string; minutes: number; intensityZone: string; reps: number; restMinutes: number }
export interface OwnSession { id: string; name: string; sport: string; steps: OwnStep[]; days: string[]; dates: string[]; since: string }
export interface ExerciseDay { date: string; best: string; sets: number; volumeKg: number; e1rm: number | null }
export interface ExerciseHistory { name: string; days: ExerciseDay[]; chart: Metric | null; records: Milestone[] }
export interface Routine { id: string; name: string; exercises: RoutineExercise[]; days: string[]; rir: number; since: string }
/** Una marca del dibujo de un ejercicio (FigureG.kt): trazo o área con `d`; sin él, un círculo. */
export interface Mark { role: string; d: string; w: number; x: number; y: number; r: number; fill: boolean }
export interface FigureView { start: Mark[]; end: Mark[]; startLabel: string; endLabel: string; front: Mark[]; back: Mark[] }

// Calendario y Progreso (Screens.kt): solo lo que pinta la web
export interface DoneActivity { title: string; sport: string; minutes: number; start: string | null; source: string | null
  id: string | null; detail: string | null; subtitle: string | null; outside: boolean }
export interface CalendarDay { date: string; dayOfMonth: number; inMonth: boolean; isToday: boolean; planned: PlanItem[]; done: DoneActivity[]; manual: string[] }
/** La semana del día elegido, debajo del mes (CalendarWeek.kt). */
export interface WeekSession { title: string; sport: string; detail: string; done: boolean; slot: string | null; movable: boolean }
export interface WeekDayRow { date: string; label: string; spoken: string; isToday: boolean; sessions: WeekSession[]; empty: string }
export interface CalendarWeek { title: string; totals: string; days: WeekDayRow[] }
export interface MonthScreen { title: string; year: number; month: number; weeks: CalendarDay[][] }
export interface Point { date: string; value: number }
export interface Metric { key: string; label: string; unit: string; explanation: string; points: Point[]; latest: number | null
  normalLow: number | null; normalHigh: number | null; higherIsBetter: boolean | null; source: string | null
  trend: Point[]; change: string | null; changeGood: boolean | null
  // «Tu rango» del núcleo (Charts.kt, decisión 8): la web no lo calcula, lo pinta
  judged: number | null; valueText: string; valueNote: string | null; rangeState: RangeState; rangeText: string | null; rangeTone: Tone }
export type RangeState = "NONE" | "IN" | "ABOVE" | "BELOW"
export interface ZoneRow { zone: string; label: string; minutes: number; text: string; top: boolean; meaning: string }
export interface ChartView { points: Point[]; trend: Point[]; summary: string; fromLabel: string; toLabel: string; empty: string | null }
export type WeekState = "DONE" | "UNDER" | "CURRENT"
export interface WeeklyChart { summary: string; bars: { date: string; minutes: number; state: WeekState }[]; top: number; target: number; labels: string[] }
export interface LoadRow { label: string; value: string; detail: string }
export interface RecentActivity { date: string; title: string; sport: string; minutes: number; detail: string | null; zoneMinutes: number[]; zones: ZoneRow[]
  source: string | null; own: string | null }
export interface ProgressScreen { linked: boolean; metrics: Metric[]; weeklyMinutes: Point[]; weeklyTarget: number; weeklyTargetNote: string
  status: { state: string; label: string; text: string; tone: Tone } | null; weeklyChart: WeeklyChart | null; load: LoadRow[]; loadNote: string
  predictions: { distance: string; time: string }[]; predictionSource: string | null; recent: RecentActivity[]; garminNote: string | null
  milestones: Milestone[]; strengthRecords: Milestone[]; thresholds: { label: string; value: string; explanation: string }[]
  measures: Metric[]; curves: Curve[]; badges: BadgesScreen | null }
export interface Curve { title: string; note: string | null; rows: { duration: string; recent: string; best: string }[] }
export interface BadgeView { id: string; title: string; text: string; group: string; points: number; earned: string | null; progress: string | null; fraction: number }
export interface BadgesScreen { level: number; points: number; nextLevel: string | null; earned: BadgeView[]; next: BadgeView[]; garminNote: string | null }
export interface XY { x: number; y: number }
export interface TrackColoring { key: string; label: string; runs: { zone: string; points: XY[] }[]; legend: { zone: string; text: string }[] }
export interface TrackView { box: { x: number; y: number; w: number; h: number }; start: XY; end: XY; markEvery: number; marks: { km: number; at: XY }[]
  scaleLength: number; scaleLabel: string; colorings: TrackColoring[] }
export interface Reading { x: number; time: string; label: string; at: XY | null; km: string; speed: string; hr: string; altitude: string }
export interface ActivityRow { id: string; date: string; title: string; sport: string; detail: string | null }
export interface ActivityScreen { id: string; title: string; dateLabel: string; sport: string; stats: { label: string; value: string }[]; zoneMinutes: number[]
  laps: { n: number; time: string; distance: string; pace: string; hr: string; label: string }[]; bests: { label: string; value: string }[]
  charts: { label: string; low: string; high: string; lines: XY[][]; summary: string; constant: string | null; from: string; to: string }[]
  track: XY[]; source: string; gear: string | null; zones: ZoneRow[]
  deletable: boolean; note: string | null; bestsTitle: string; zonesTitle: string; trackSummary: string
  route: TrackView | null; readings: Reading[] }
export interface GearRow { id: string; name: string; sport: string; label: string; km: string; detail: string; warning: string | null; inUse: boolean; retired: boolean
  uses: { activity: string; text: string }[]; since: string; startKm: number; limitKm: number | null }
export interface GearScreen { rows: GearRow[]; garminNote: string | null }
export interface Milestone { title: string; value: string; date: string | null; source: string | null }
// Widgets de Hoy (Widgets.kt): readiness y week se pintan con TodayScreen; los demás, con estos textos
export interface WidgetView { key: string; title: string; wide: boolean; value: string | null; unit: string; detail: string | null; empty: string | null
  target: string | null }  // la dirección que abre al tocarlo (R3a P2)
// La hoja «Mover» (Move.kt): cada día que queda de la semana con lo que pasaría; sin acción, no se puede elegir
export interface MoveDay { date: string; day: string; note: string; action: string | null }
export interface MoveSheet { title: string; text: string; days: MoveDay[] }
export interface WidgetChoice { key: string; title: string; description: string; inUse: boolean }

// Entrenar ahora o apuntarla después (StrengthFlow.kt del núcleo)
export interface StrengthButtons { open: string | null; after: string | null; half: { done: number; sets: number } | null }
export interface DoneRow { exercise: string; sets: number; weightKg: number | null; reps: number; timed: boolean }
