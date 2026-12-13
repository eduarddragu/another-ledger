package dev.eduarddragu.anotherledger.domain

import java.time.LocalDate

/**
 * Short, dry editorial lines for Home's header, rotating daily per situation (same voice as the
 * sibling apps: plain English, full stops, no em dashes).
 */
object Copy {
  fun homeLine(snap: DashboardSnapshot): String {
    val seed = snap.today.toEpochDay()
    val toGoal = snap.monthsToGoal
    val rate = snap.savingsRate ?: 0
    return when {
      toGoal == 0 ->
        pick(
          seed,
          "Goal reached. Time to pick the next one.",
          "Target hit. Everything past here is bonus.",
          "You got there. Name the next one when ready.",
        )
      toGoal != null && toGoal == 1 ->
        pick(
          seed,
          "~1 month to your goal. Almost there.",
          "One month out. Stay steady.",
          "~1 month left to the goal. Home stretch.",
        )
      toGoal != null && toGoal in 2..3 ->
        pick(
          seed,
          "~$toGoal months to your goal. Almost there.",
          "Only ~$toGoal months out. Stay steady.",
          "~$toGoal months left to the goal. Home stretch.",
        )
      toGoal != null ->
        pick(
          seed,
          "~$toGoal months to your goal. Keep it up.",
          "~$toGoal months out at this pace. Steady wins.",
          "At this pace, ~$toGoal months to your goal.",
          "~$toGoal months to go. Boring and effective.",
        )
      !snap.paid ->
        pick(
          seed,
          "Add this month's pay and the rest falls into place.",
          "Log your pay to see what's left this month.",
        )
      rate <= 0 ->
        pick(
          seed,
          "A heavy month. The next one starts clean.",
          "Tight one this month. Reset on the first.",
          "More out than in so far. Happens.",
        )
      rate >= 50 ->
        pick(
          seed,
          "Over half kept so far. Clean month.",
          "More than half stays with you. Quietly solid.",
          "Strong month. Keep it steady.",
        )
      else ->
        pick(
          seed,
          "The month is going your way.",
          "Spending is behaving itself.",
          "Steady month so far. Keep it quiet.",
          "In the green. No drama.",
        )
    }
  }

  private fun pick(seed: Long, vararg options: String): String =
    options[((seed % options.size) + options.size).toInt() % options.size]
}
