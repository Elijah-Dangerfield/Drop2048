package com.dangerfield.drop2048.libraries.leaderboards

/**
 * Every board this game keeps, and the id it is filed under in the store's
 * console.
 *
 * A leaderboard is a shared room, and splitting a small player base across many
 * rooms empties all of them. So the test each candidate had to pass was not
 * "could this be a leaderboard" but "would a stranger's name be next to yours on
 * it in week one".
 *
 * - **[AllTimeScore]** was the headline until D34 made [WeeklyScore] the board
 *   every entry point opens. It is still kept and still one tap away. It was
 *   Endless-only while a second mode existed (D19), because a Daily score was
 *   set on a seed everybody else also played and is not the same quantity. D27
 *   removed the mode; every finished run lands here now.
 * - **[WeeklyScore]** is the same number in a rolling window. An all-time board
 *   is unwinnable for a newcomer and the standard answer is a window everybody
 *   starts level in. Game Center supports exactly that natively as a recurring
 *   leaderboard, so this is the same submitted value on a board the platform
 *   resets — nothing here computes a week.
 *
 * **There was almost a third** (D24). SPEC 15 asked for a board over the Daily
 * Challenge and it was dropped before it shipped: a single seed with a capped
 * number of attempts has a ceiling that is a property of the seed rather than of
 * the player, so the table would rank who got the luckiest drops rather than who
 * plays well. That argument is the one to reach for the next time a shared-board
 * mode is proposed; the mode itself went in D27.
 *
 * ## Recurring boards are not deduplicated
 *
 * [recurring] says the platform resets this board's window on its own schedule.
 * `RealLeaderboards` remembers the best value it has already had accepted and
 * declines to resend anything no better — which is right for an all-time board
 * and **wrong** for a recurring one, because the reset happens on the platform's
 * clock and nothing on this side can see it. A player whose app was alive across
 * a Monday boundary would have their first score of the new week dropped for not
 * beating last week's, and would then be absent from the new board entirely.
 *
 * The fix is to not deduplicate these at all rather than to model the window
 * here. Modelling it means agreeing with a recurrence start the owner typed into
 * App Store Connect, and a disagreement is the same silent skip in a form that
 * is harder to find. The cost of not modelling it is one network call per run on
 * a fire-and-forget path.
 *
 * ## The ids
 *
 * Committed constants rather than remote config: an id is a store operation, and
 * a config outage that blanked one would take the board down with it. They are
 * typed by hand into App Store Connect and must match exactly.
 *
 * **Neither exists in App Store Connect yet** — that is an owner task and it is
 * on `docs/OWNER-TODO.md`. Until they do, every submission fails and fails
 * silently, which is the same thing that happens when a player is signed out and
 * is exactly what the fail-open design in [Leaderboards] is for.
 *
 * [id] is the Game Center id. Play Games mints its own and needs only one: a
 * Play leaderboard carries daily, weekly and all-time views of the same
 * submissions, so Android files both of these under a single board id and sends
 * each score once (D34). That id is not a constant here because the Play Games
 * project id beside it has to be an Android string resource; both live in
 * `apps/compose/src/androidMain/res/values/play_games_ids.xml`.
 */
enum class Leaderboard(val id: String, val recurring: Boolean) {

    /** Best Endless score, all time. The board this feature is for. */
    AllTimeScore("com.dangerfield.drop2048.leaderboard.score_alltime", recurring = false),

    /** Best Endless score this week, on the platform's own recurring window. */
    WeeklyScore("com.dangerfield.drop2048.leaderboard.score_weekly", recurring = true),
}
