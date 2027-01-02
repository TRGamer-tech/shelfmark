package ch.schmidtbit.shelfmark.ui.stats

import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import ch.schmidtbit.shelfmark.data.stats.Diary
import ch.schmidtbit.shelfmark.data.stats.GoalMath
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.data.stats.LibraryStats
import ch.schmidtbit.shelfmark.data.stats.Milestone
import ch.schmidtbit.shelfmark.data.stats.MilestoneCategory
import ch.schmidtbit.shelfmark.data.stats.MilestoneEvent
import ch.schmidtbit.shelfmark.data.stats.Milestones
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

// What the pages of the statistics count. With a few thousand books and sessions that takes longer than a frame does, so
// none of it is done on the thread that draws. Books, sessions, quotes and goals come from the database one after the
// other: a page waits for all it needs and counts once.

/** The diary of a library with nothing in it: what a page shows until the real one is there. */
internal val NoDiary = Diary(emptyList(), emptyList())

private fun LibraryRepository.written(): Flow<Diary> = combine(books, sessions) { books, sessions -> books to sessions }.conflate().map { (books, sessions) -> Diary(books, sessions) }

/** The diary of the reader, a new one whenever a book or a session changes. */
internal fun LibraryRepository.diary(): Flow<Diary> = written().flowOn(Dispatchers.Default)

/** Everything on the page of the year. */
internal class YearPage(val stats: LibraryStats, val ledger: List<LedgerEntry>, val goals: List<GoalProgress>, val piles: List<MonthPile>)

internal fun yearPageOf(diary: Diary, quotes: Int, goals: List<Goal>, today: LocalDate): YearPage {
    val stats = StatsCalculator.compute(diary, quotes, today)
    return YearPage(stats, ledgerOf(stats, diary.days.keys), standOf(goals, diary, today), finishedByMonth(diary.finished, today.year).map { pileOf(it, ::thickOf) })
}

internal fun LibraryRepository.yearPage(today: LocalDate): Flow<YearPage> =
    combine(written(), quoteCount.distinctUntilChanged(), goals) { diary, quotes, goals -> yearPageOf(diary, quotes, goals, today) }.flowOn(Dispatchers.Default)

private fun standOf(goals: List<Goal>, diary: Diary, today: LocalDate): List<GoalProgress> = goals.filter { !it.archived }.map { GoalMath.progress(it, diary, today) }

/** How far every goal is that has not been put away. */
internal fun LibraryRepository.goalsToday(today: LocalDate): Flow<List<GoalProgress>> = combine(written(), goals) { diary, goals -> standOf(goals, diary, today) }.flowOn(Dispatchers.Default)

/** Everything on the pass. */
internal class PassPage(val milestones: Map<MilestoneCategory, Milestone>, val journey: List<MilestoneEvent>)

internal fun passPageOf(diary: Diary, quotes: Int, today: LocalDate) = PassPage(Milestones.compute(diary, quotes, today).associateBy { it.category }, Milestones.timeline(diary.finished))

internal fun LibraryRepository.passPage(today: LocalDate): Flow<PassPage> =
    combine(written(), quoteCount.distinctUntilChanged()) { diary, quotes -> passPageOf(diary, quotes, today) }.flowOn(Dispatchers.Default)
