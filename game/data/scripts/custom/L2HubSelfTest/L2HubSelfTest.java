/*
 * This file is part of the L2J Mobius project.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package custom.L2HubSelfTest;

import java.io.Reader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.config.NpcConfig;
import org.l2jmobius.gameserver.config.PlayerConfig;
import org.l2jmobius.gameserver.config.custom.ChampionMonstersConfig;
import org.l2jmobius.gameserver.config.custom.CommunityBoardConfig;
import org.l2jmobius.gameserver.config.custom.L2HubWorldConfig;
import org.l2jmobius.gameserver.config.custom.PhantomHuntersConfig;
import org.l2jmobius.gameserver.data.SchemeBufferTable;
import org.l2jmobius.gameserver.data.SpawnTable;
import org.l2jmobius.gameserver.data.xml.MultisellData;
import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Attackable;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.holders.npc.BuffSkillHolder;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;
import org.l2jmobius.gameserver.handler.VoicedCommandHandler;
import org.l2jmobius.gameserver.managers.phantom.PhantomHunterManager;
import org.l2jmobius.gameserver.managers.ScriptManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.mechanics.script.LongTimeEvent;
import org.l2jmobius.gameserver.mechanics.script.Quest;
import org.l2jmobius.gameserver.data.xml.EnchantItemData;
import org.l2jmobius.gameserver.entity.item.enchant.EnchantScroll;
import org.l2jmobius.gameserver.managers.GmShopEnchantPolicy;
import org.l2jmobius.gameserver.mechanics.multisell.Ingredient;
import org.l2jmobius.gameserver.mechanics.multisell.ListContainer;
import org.l2jmobius.gameserver.entity.actor.instance.RaidBoss;
import org.l2jmobius.gameserver.managers.RaidBossSpawnManager;
import org.l2jmobius.gameserver.managers.RaidLevelAccess;

/**
 * L2Hub: самопроверка модов на сервере, без игрока (только чтение).<br>
 * Через минуту после старта, когда мир заспавнен, сверяет то, что можно проверить без клиента: баффер и GM-шоп у
 * гейткиперов (спавны и мультиселлы), бафы баффера на максимальном уровне и на 3 часа, чемпионов в мире, доску Alt+B,
 * команды .buddy и .hunters, окно моба по Shift+клику, фантомов, сезонные события (календарь L2HubEvents.ini). Итог — строки в лог и log/L2HubSelfTest.json
 * (его читает лаунчер). Выключить — Enabled = False в config/Custom/L2HubSelfTest.ini.
 * @author L2Hub
 */
public class L2HubSelfTest
{
	// L2Hub: язык наших текстов (tools/l2hub_lang.py): L2HubLanguage в config/Custom/L2HubWorld.ini — ru или en, лаунчер пишет его
	// по языку окна. Строки в коде — по-русски, tr() при en подменяет их английскими из L2HUB_EN; чего там нет — по-русски.
	private static final boolean L2HUB_ENGLISH = l2hubEnglish();
	private static final java.util.Map<String, String> L2HUB_EN = java.util.Map.ofEntries(
		java.util.Map.entry("Баффер у гейткиперов", "Buffer at gatekeepers"),
		java.util.Map.entry("GM-шоп у гейткиперов", "GM shop at gatekeepers"),
		java.util.Map.entry("GM-шоп: мультиселлы", "GM shop: multisells"),
		java.util.Map.entry("Баффер: бафы на максимуме", "Buffer: buffs at max level"),
		java.util.Map.entry("Бафы на 3 часа", "3-hour buffs"),
		java.util.Map.entry("Чемпионы", "Champions"),
		java.util.Map.entry("Доска Alt+B", "Alt+B board"),
		java.util.Map.entry("Команды .buddy и .hunters", ".buddy and .hunters commands"),
		java.util.Map.entry("Живой мир: .daily и .raid", "Living world: .daily and .raid"),
		java.util.Map.entry("Окно моба по Shift+клику", "Monster window on Shift+click"),
		java.util.Map.entry("Фантомы", "Phantoms"),
		java.util.Map.entry("Сезонные события", "Seasonal events"),
		java.util.Map.entry("Суперчемпионы", "Super champions"),
		java.util.Map.entry("Мир сейчас: .world", "World now: .world"),
		java.util.Map.entry("Нашествие эльпи", "Elpy invasion"),
		java.util.Map.entry("Летопись мира", "World Annals"),
		java.util.Map.entry("Олимпиада малого мира", "Small-world Olympiad"),
		java.util.Map.entry("Семь печатей малого мира", "Small-world Seven Signs"),
		java.util.Map.entry("Эпики малого мира", "Small-world epic bosses"),
		java.util.Map.entry("Фейки в городах", "Town fakes"),
		java.util.Map.entry("Гробницы малого мира", "Small-world Four Sepulchers"),
		java.util.Map.entry("Разлом малого мира", "Small-world Rift"),
		java.util.Map.entry("Автолут", "Auto loot"),
		java.util.Map.entry("Мастер дворянства", "Noblesse master"),
		java.util.Map.entry("нет TownNoblesse в L2HubTown.ini — мод 0264 не наложен", "no TownNoblesse in L2HubTown.ini — mod 0264 is not applied"),
		java.util.Map.entry("выключен (TownNoblesse = False в L2HubTown.ini)", "off (TownNoblesse = False in L2HubTown.ini)"),
		java.util.Map.entry("TownNoblesse включён, а в NoblessMaster.ini Enabled = False — мастер не ответит", "TownNoblesse is on, but NoblessMaster.ini has Enabled = False — the master will not answer"),
		java.util.Map.entry(" (бафферов ", " (buffers "),
		java.util.Map.entry("), дворянство с ", "), noblesse from level "),
		java.util.Map.entry("-го уровня за ", " for "),
		java.util.Map.entry(" адены", " adena"),
		java.util.Map.entry(" предмета ", " of item "),
		java.util.Map.entry("Рейды без уровневых штрафов", "Raids without level penalties"),
		java.util.Map.entry("нет config/Custom/EpicLevelAccess.ini", "no config/Custom/EpicLevelAccess.ini"),
		java.util.Map.entry("эпики — ", "epics — "),
		java.util.Map.entry(", все РБ — ", ", all raid bosses — "),
		java.util.Map.entry("; живого РБ в мире нет, расчёт не проверен", "; no live raid boss in the world, calculation not checked"),
		java.util.Map.entry("): разница уровней для дропа ", "): level difference for drop "),
		java.util.Map.entry(", проклятие персонажу на 20 выше — ", ", curse for a character 20 levels higher — "),
		java.util.Map.entry("да", "yes"),
		java.util.Map.entry("Виды свитков в GM-шопе", "Scroll types in the GM shop"),
		java.util.Map.entry("нет config/Custom/GmShopEnchantScrolls.ini", "no config/Custom/GmShopEnchantScrolls.ini"),
		java.util.Map.entry("ограничение — ", "restriction — "),
		java.util.Map.entry("; свитков по видам: ", "; scrolls by type: "),
		java.util.Map.entry("; списков GM-шопа ", "; GM shop lists "),
		java.util.Map.entry(", запрещённых товаров в них нет", ", no forbidden goods in them"),
		java.util.Map.entry(", запрещённые товары: ", ", forbidden goods: "),
		java.util.Map.entry("живым — ", "regular mobs: "),
		java.util.Map.entry(", травы — ", ", herbs: "),
		java.util.Map.entry(", рейды — ", ", raids: "),
		java.util.Map.entry("ошибка проверки: ", "check failed: "),
		java.util.Map.entry("выключен (", "disabled ("),
		java.util.Map.entry(" = False в L2HubTown.ini), в мире ", " = False in L2HubTown.ini), in the world "),
		java.util.Map.entry("в мире ", "in the world "),
		java.util.Map.entry(" из ", " of "),
		java.util.Map.entry(", нет шаблона NPC ", ", no NPC template "),
		java.util.Map.entry("списков в окнах ", "lists in windows "),
		java.util.Map.entry(", все загружены", ", all loaded"),
		java.util.Map.entry(", нет: ", ", missing: "),
		java.util.Map.entry("бафов ", "buffs "),
		java.util.Map.entry(", все на максимальном уровне", ", all at max level"),
		java.util.Map.entry(", ниже максимума: ", ", below max: "),
		java.util.Map.entry("EnableModifySkillDuration выключен в Player.ini — бафы стандартной длины", "EnableModifySkillDuration is off in Player.ini — buffs have standard duration"),
		java.util.Map.entry("в SkillDurationList ", "SkillDurationList has "),
		java.util.Map.entry(" скиллов", " skills"),
		java.util.Map.entry(", все бафы баффера — 3 часа", ", all buffer buffs last 3 hours"),
		java.util.Map.entry(", бафы баффера короче 3 часов: ", ", buffer buffs shorter than 3 hours: "),
		java.util.Map.entry("ChampionEnable выключен в ChampionMonsters.ini", "ChampionEnable is off in ChampionMonsters.ini"),
		java.util.Map.entry("монстров в мире ", "monsters in the world "),
		java.util.Map.entry(", синих ", ", blue "),
		java.util.Map.entry(", красных ", ", red "),
		java.util.Map.entry("зарегистрирована", "registered"),
		java.util.Map.entry("не зарегистрирована", "not registered"),
		java.util.Map.entry(", главная — ", ", home page: "),
		java.util.Map.entry("нет", "none"),
		java.util.Map.entry("есть", "present"),
		java.util.Map.entry("выключены (WorldDaily)", "disabled (WorldDaily)"),
		java.util.Map.entry(", рейды пешек ", ", pawn raids "),
		java.util.Map.entry(", окно ", ", window "),
		java.util.Map.entry("по-русски", "in Russian"),
		java.util.Map.entry("не по-русски", "not in Russian"),
		java.util.Map.entry("фантомов в мире ", "phantoms in the world "),
		java.util.Map.entry(", из них пешек ", ", pawns among them "),
		java.util.Map.entry(", живых игроков ", ", live players "),
		java.util.Map.entry(" по ", " until "),
		java.util.Map.entry("загружено ", "loaded "),
		java.util.Map.entry(", сейчас не идёт ни одно", ", none running now"),
		java.util.Map.entry(", идёт: ", ", running: "),
		java.util.Map.entry("нет ключей SuperChampion* в ChampionMonsters.ini — мод 0020 не наложен", "no SuperChampion* keys in ChampionMonsters.ini — mod 0020 is not applied"),
		java.util.Map.entry("выключены (", "disabled ("),
		java.util.Map.entry("вкл, шанс ", "on, chance "),
		java.util.Map.entry(" %, живых в мире ", " %, alive in the world "),
		java.util.Map.entry("нет команды .world — мод 0022 не наложен или скрипт L2HubWorldInfo не загрузился", "no .world command — mod 0022 is not applied or the L2HubWorldInfo script did not load"),
		java.util.Map.entry(".world есть, но log/L2HubWorld.json не записан", ".world is present, but log/L2HubWorld.json was not written"),
		java.util.Map.entry(".world есть, L2HubWorld.json обновлён ", ".world is present, L2HubWorld.json updated "),
		java.util.Map.entry(" с назад", " s ago"),
		java.util.Map.entry("нет скрипта Elpies", "no Elpies script"),
		java.util.Map.entry("расписания L2Hub нет (ключей Elpies* в L2HubEvents.ini нет) — только командой GM", "no L2Hub schedule (no Elpies* keys in L2HubEvents.ini) — GM command only"),
		java.util.Map.entry("выключено (Elpies = False в L2HubEvents.ini)", "disabled (Elpies = False in L2HubEvents.ini)"),
		java.util.Map.entry("вкл, расписания нет — только командой GM", "on, no schedule — GM command only"),
		java.util.Map.entry("вкл, ", "on, "),
		java.util.Map.entry(", следующий старт ", ", next start "),
		java.util.Map.entry(", только при живом игроке", ", only with a live player online"),
		java.util.Map.entry("нет скрипта L2HubChronicle — мод 0023 не наложен", "no L2HubChronicle script — mod 0023 is not applied"),
		java.util.Map.entry("записей пока нет, папка log ", "no entries yet, the log folder is "),
		java.util.Map.entry("доступна для записи", "writable"),
		java.util.Map.entry("недоступна для записи!", "not writable!"),
		java.util.Map.entry("доступен для записи", "writable"),
		java.util.Map.entry("только для чтения!", "read-only!"),
		java.util.Map.entry(", записей ", ", entries "),
		java.util.Map.entry("подготовка", "preparation"),
		java.util.Map.entry("соревнование", "competition"),
		java.util.Map.entry("подсчёт итогов", "results"),
		java.util.Map.entry("действие печатей", "seal validation"),
		java.util.Map.entry(" дн. ", " d "),
		java.util.Map.entry(" ч", " h"),
		java.util.Map.entry(" ч ", " h "),
		java.util.Map.entry(" мин", " min"),
		java.util.Map.entry("в Olympiad.ini нет пометок «L2Hub (малый мир)» — мод 0025 не наложен", "Olympiad.ini has no «L2Hub (малый мир)» marks — mod 0025 is not applied"),
		java.util.Map.entry("матч, как только записались: по классу ", "a match as soon as players sign up: class-based "),
		java.util.Map.entry(", без класса ", ", non-class "),
		java.util.Map.entry("; период героев ", "; hero period "),
		java.util.Map.entry("выключена (OlympiadEnabled = False в Olympiad.ini); ", "disabled (OlympiadEnabled = False in Olympiad.ini); "),
		java.util.Map.entry(", сейчас подсчёт героев", ", heroes are being counted now"),
		java.util.Map.entry(", до конца нынешнего ", ", the current one ends in "),
		java.util.Map.entry("; матчи сейчас ", "; matches are "),
		java.util.Map.entry("идут", "running"),
		java.util.Map.entry("не идут", "not running"),
		java.util.Map.entry("в Feature.ini нет пометок «L2Hub (малый мир)» — мод 0026 не наложен", "Feature.ini has no «L2Hub (малый мир)» marks — mod 0026 is not applied"),
		java.util.Map.entry("катакомбы — ", "catacombs — "),
		java.util.Map.entry("открыты всем", "open to everyone"),
		java.util.Map.entry("по печатям", "by the seals"),
		java.util.Map.entry(", некрополи — ", ", necropolises — "),
		java.util.Map.entry(", Фестиваль тьмы — от ", ", Festival of Darkness — from "),
		java.util.Map.entry("; сейчас ", "; now "),
		java.util.Map.entry("период ", "period "),
		java.util.Map.entry(", до смены ", ", changes in "),
		java.util.Map.entry("нет SmallWorldEpics в GrandBossConfig — мод 0028 не наложен", "no SmallWorldEpics in GrandBossConfig — mod 0028 is not applied"),
		java.util.Map.entry("живых эпиков в мире нет", "no epic bosses alive in the world"),
		java.util.Map.entry("живы: ", "alive: "),
		java.util.Map.entry("выключены (SmallWorldEpics = False) — эпики как у Mobius; ", "disabled (SmallWorldEpics = False) — epic bosses as in Mobius; "),
		java.util.Map.entry("вкл: респаун — ", "on: respawn — "),
		java.util.Map.entry(" % официального (Антарас — раз в ", " % of official (Antharas — every "),
		java.util.Map.entry(" ч вместо ", " h instead of "),
		java.util.Map.entry(", а должно быть ", ", but should be "),
		java.util.Map.entry(" — пересчёт не сработал", " — the recalculation did not work"),
		java.util.Map.entry("), ожидание Антараса и Валакаса — ", "), Antharas and Valakas wait — "),
		java.util.Map.entry(" мин, к Белету — от ", " min, Beleth from "),
		java.util.Map.entry("нет data/L2HubTownFakes.xml — мод 0031 не наложен", "no data/L2HubTownFakes.xml — mod 0031 is not applied"),
		java.util.Map.entry("выключены (EnableFakePlayers = False в FakePlayers.ini)", "disabled (EnableFakePlayers = False in FakePlayers.ini)"),
		java.util.Map.entry("выключены (TownFakesDensity = 0 в L2HubTownFakes.ini)", "disabled (TownFakesDensity = 0 in L2HubTownFakes.ini)"),
		java.util.Map.entry("скрипт L2HubTownFakes не загрузился — причина в логе сервера", "the L2HubTownFakes script did not load — see the server log"),
		java.util.Map.entry(" по расписанию (плотность ", " by schedule (density "),
		java.util.Map.entry(" %; утром, вечером и ночью выходят не все)", " %; not all of them come out in the morning, evening and at night)"),
		java.util.Map.entry("нет SmallWorldSepulchers в GeneralConfig — мод 0033 не наложен", "no SmallWorldSepulchers in GeneralConfig — mod 0033 is not applied"),
		java.util.Map.entry("скрипт FourSepulchers не загрузился — причина в логе сервера", "the FourSepulchers script did not load — see the server log for the reason"),
		java.util.Map.entry("менеджеров гробниц в мире ", "sepulcher managers in the world: "),
		java.util.Map.entry(" из 4", " of 4"),
		java.util.Map.entry("выключены (SmallWorldSepulchers = False) — пати от четырёх, как у Mobius; ", "disabled (SmallWorldSepulchers = False) — a party of four, as in Mobius; "),
		java.util.Map.entry("вкл: пати от ", "on: a party of "),
		java.util.Map.entry(", квест 620 и пропуск — только у живых; ", ", quest 620 and the pass — living players only; "),
		java.util.Map.entry("нет SmallWorldRift в GeneralConfig — мод 0035 не наложен", "no SmallWorldRift in GeneralConfig — mod 0035 is not applied"),
		java.util.Map.entry("пати от ", "a party of "),
		java.util.Map.entry(", вход новичков — ", ", Recruit entry — "),
		java.util.Map.entry(" фрагментов; Rift Post в мире: ", " fragments; Rift Posts in the world: "),
		java.util.Map.entry("выключен (SmallWorldRift = False) — фрагменты платит каждый, как у Mobius; ", "disabled (SmallWorldRift = False) — everyone pays fragments, as in Mobius; "),
		java.util.Map.entry("вкл: фрагменты платят только живые; ", "on: only living players pay fragments; "),
		java.util.Map.entry("вкл", "on"),
		java.util.Map.entry("выкл", "off"),
		java.util.Map.entry(", в мире ", ", in the world "));
	
	private static boolean l2hubEnglish()
	{
		final java.util.Properties config = new java.util.Properties();
		try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(java.nio.file.Paths.get("./config/Custom/L2HubWorld.ini"), java.nio.charset.StandardCharsets.UTF_8))
		{
			config.load(reader);
		}
		catch (Exception e)
		{
			return false;
		}
		return "en".equalsIgnoreCase(config.getProperty("L2HubLanguage", "ru").trim());
	}
	
	private static String tr(String text)
	{
		return L2HUB_ENGLISH ? L2HUB_EN.getOrDefault(text, text) : text;
	}
	
	private static final Logger LOGGER = Logger.getLogger(L2HubSelfTest.class.getName());
	private static final Path CONFIG = Paths.get("./config/Custom/L2HubSelfTest.ini");
	private static final Path REPORT = Paths.get("./log/L2HubSelfTest.json");
	private static final Path TOWN_SPAWNS = Paths.get("./data/spawns/Custom/L2HubTownNpcs.xml");
	private static final Path NPC_VIEW_DROP = Paths.get("./data/lang/ru/data/html/mods/NpcView/DropList.htm") /* L2Hub: окна по языку — русское окно в data/lang/ru */;
	private static final Path MERCHANT_HTML = Paths.get("./data/html/merchant");
	private static final int TOWN_BUFFER = 50008;
	private static final int TOWN_SHOP = 50010;
	private static final int BUFF_DURATION = 10800;
	private static final long FIRST_DELAY = 60_000;
	private static final long RETRY_DELAY = 30_000;
	private static final int ATTEMPTS = 10;

	private record Check(String name, boolean ok, String detail)
	{
	}

	private interface Probe
	{
		Check run() throws Exception;
	}

	private L2HubSelfTest()
	{
		ThreadPool.schedule(() -> run(1), FIRST_DELAY);
	}

	private void run(int attempt)
	{
		// Спавны поднимаются после скриптов: ждём, пока в мире появятся наши городские NPC.
		if ((SpawnTable.getInstance().getSpawnCount(TOWN_BUFFER) == 0) && (attempt < ATTEMPTS))
		{
			ThreadPool.schedule(() -> run(attempt + 1), RETRY_DELAY);
			return;
		}

		final List<Check> checks = new ArrayList<>();
		probe(checks, tr("Баффер у гейткиперов"), () -> townNpc(TOWN_BUFFER));
		probe(checks, tr("GM-шоп у гейткиперов"), () -> townNpc(TOWN_SHOP));
		probe(checks, tr("Мастер дворянства"), L2HubSelfTest::noblesse); // L2Hub 0264
		probe(checks, tr("GM-шоп: мультиселлы"), L2HubSelfTest::shopMultisells);
		probe(checks, tr("Баффер: бафы на максимуме"), L2HubSelfTest::bufferLevels);
		probe(checks, tr("Бафы на 3 часа"), L2HubSelfTest::buffDurations);
		probe(checks, tr("Чемпионы"), L2HubSelfTest::champions);
		probe(checks, tr("Доска Alt+B"), L2HubSelfTest::board);
		probe(checks, tr("Команды .buddy и .hunters"), L2HubSelfTest::voiced);
		probe(checks, tr("Живой мир: .daily и .raid"), L2HubSelfTest::world);
		probe(checks, tr("Окно моба по Shift+клику"), L2HubSelfTest::npcView);
		probe(checks, tr("Фантомы"), L2HubSelfTest::phantoms);
		probe(checks, tr("Сезонные события"), L2HubSelfTest::seasonalEvents);
		probe(checks, tr("Суперчемпионы"), L2HubSelfTest::superChampions); // L2Hub 0024: моды живого мира
		probe(checks, tr("Мир сейчас: .world"), L2HubSelfTest::worldInfo);
		probe(checks, tr("Нашествие эльпи"), L2HubSelfTest::elpies);
		probe(checks, tr("Летопись мира"), L2HubSelfTest::chronicle);
		probe(checks, tr("Олимпиада малого мира"), L2HubSelfTest::olympiad); // L2Hub 0032: моды малого мира
		probe(checks, tr("Семь печатей малого мира"), L2HubSelfTest::sevenSigns);
		probe(checks, tr("Эпики малого мира"), L2HubSelfTest::epics);
		probe(checks, tr("Фейки в городах"), L2HubSelfTest::townFakes);
		probe(checks, tr("Гробницы малого мира"), L2HubSelfTest::sepulchers);
		probe(checks, tr("Разлом малого мира"), L2HubSelfTest::rift);
		probe(checks, tr("Рейды без уровневых штрафов"), L2HubSelfTest::raidPenalties); // L2Hub 0263
		probe(checks, tr("Виды свитков в GM-шопе"), L2HubSelfTest::gmShopScrolls); // L2Hub 0415
		probe(checks, tr("Автолут"), () -> new Check("", true, tr("живым — ") + onOff(PlayerConfig.AUTO_LOOT) + tr(", травы — ") + onOff(PlayerConfig.AUTO_LOOT_HERBS) + tr(", рейды — ") + onOff(PlayerConfig.AUTO_LOOT_RAIDS)));

		final long ok = checks.stream().filter(Check::ok).count();
		LOGGER.info("L2Hub проверка модов: " + ok + " из " + checks.size() + " в порядке.");
		for (Check check : checks)
		{
			if (check.ok())
			{
				LOGGER.info("L2Hub проверка модов: " + check.name() + " — " + check.detail());
			}
			else
			{
				LOGGER.warning("L2Hub проверка модов: " + check.name() + " — " + check.detail());
			}
		}
		writeReport(checks);
	}

	private static void probe(List<Check> checks, String name, Probe probe)
	{
		try
		{
			final Check check = probe.run();
			checks.add(new Check(name, check.ok(), check.detail()));
		}
		catch (Throwable e)
		{
			checks.add(new Check(name, false, tr("ошибка проверки: ") + e));
		}
	}

	/**
	 * L2Hub 0264: мастер дворянства у гейткиперов (по образцу Interlude). Выключен в L2HubTown.ini — в мире его нет; включён —
	 * NoblessMaster.ini включён и мастер стоит хотя бы у одного баффера.
	 */
	private static Check noblesse() throws Exception
	{
		final String config = "org.l2jmobius.gameserver.config.custom.NoblessMasterConfig";
		final Properties town = customIni("L2HubTown.ini");
		final int npcId = ((Number) staticField(config, "NOBLESS_MASTER_NPCID")).intValue();
		final int masters = SpawnTable.getInstance().getSpawnCount(npcId);
		if (town.getProperty("TownNoblesse") == null)
		{
			return new Check("", false, tr("нет TownNoblesse в L2HubTown.ini — мод 0264 не наложен"));
		}
		if (!isTrue(town, "TownNoblesse", "False"))
		{
			return new Check("", masters == 0, tr("выключен (TownNoblesse = False в L2HubTown.ini)") + tr(", в мире ") + masters);
		}
		if (!Boolean.TRUE.equals(staticField(config, "NOBLESS_MASTER_ENABLED")))
		{
			return new Check("", false, tr("TownNoblesse включён, а в NoblessMaster.ini Enabled = False — мастер не ответит"));
		}
		final int itemId = ((Number) staticField(config, "NOBLESS_MASTER_ITEM_ID")).intValue();
		final String count = String.format(java.util.Locale.ROOT, "%,d", ((Number) staticField(config, "NOBLESS_MASTER_ITEM_COUNT")).longValue()).replace(',', ' ');
		return new Check("", masters > 0, tr("в мире ") + masters + tr(" (бафферов ") + SpawnTable.getInstance().getSpawnCount(TOWN_BUFFER) + tr("), дворянство с ") + staticField(config, "NOBLESS_MASTER_LEVEL_REQUIREMENT") + tr("-го уровня за ") + count + ((itemId == 57) ? tr(" адены") : (tr(" предмета ") + itemId)));
	}
	
	private static Check townNpc(int npcId) throws Exception
	{
		// Выключено в L2HubTown.ini (мод 0018) — NPC убраны нарочно, это не ошибка.
		final String key = npcId == TOWN_BUFFER ? "TownBuffer" : "TownGmShop";
		final Path town = Paths.get("./config/Custom/L2HubTown.ini");
		if (Files.isRegularFile(town))
		{
			final Properties properties = new Properties();
			try (Reader reader = Files.newBufferedReader(town, StandardCharsets.UTF_8))
			{
				properties.load(reader);
			}
			if ("false".equalsIgnoreCase(properties.getProperty(key, "True").trim()))
			{
				return new Check("", true, tr("выключен (") + key + tr(" = False в L2HubTown.ini), в мире ") + SpawnTable.getInstance().getSpawnCount(npcId));
			}
		}
		final int expected = count(Files.readString(TOWN_SPAWNS, StandardCharsets.UTF_8), "id=\"" + npcId + "\"");
		final int spawned = SpawnTable.getInstance().getSpawnCount(npcId);
		final boolean template = NpcData.getInstance().getTemplate(npcId) != null;
		return new Check("", template && (expected > 0) && (spawned == expected), tr("в мире ") + spawned + tr(" из ") + expected + (template ? "" : tr(", нет шаблона NPC ") + npcId));
	}

	@SuppressWarnings("unchecked")
	private static Check shopMultisells() throws Exception
	{
		final Field field = MultisellData.class.getDeclaredField("_entries");
		field.setAccessible(true);
		final Map<Integer, ?> entries = (Map<Integer, ?>) field.get(MultisellData.getInstance());
		final TreeSet<Integer> ids = new TreeSet<>();
		try (DirectoryStream<Path> files = Files.newDirectoryStream(MERCHANT_HTML, TOWN_SHOP + "*.htm"))
		{
			for (Path file : files)
			{
				final Matcher m = Pattern.compile("multisell (\\d+)").matcher(Files.readString(file, StandardCharsets.UTF_8));
				while (m.find())
				{
					ids.add(Integer.parseInt(m.group(1)));
				}
			}
		}
		final List<Integer> missing = ids.stream().filter(id -> !entries.containsKey(id)).toList();
		return new Check("", !ids.isEmpty() && missing.isEmpty(), tr("списков в окнах ") + ids.size() + (missing.isEmpty() ? tr(", все загружены") : tr(", нет: ") + missing));
	}

	private static Check bufferLevels()
	{
		final TreeSet<Integer> ids = bufferSkills();
		final List<String> low = new ArrayList<>();
		for (int id : ids)
		{
			final BuffSkillHolder holder = SchemeBufferTable.getInstance().getAvailableBuff(id);
			final int max = SkillData.getInstance().getMaxLevel(id);
			if ((holder != null) && (holder.getLevel() < max))
			{
				low.add(id + " (" + holder.getLevel() + tr(" из ") + max + ")");
			}
		}
		return new Check("", !ids.isEmpty() && low.isEmpty(), tr("бафов ") + ids.size() + (low.isEmpty() ? tr(", все на максимальном уровне") : tr(", ниже максимума: ") + low));
	}

	private static Check buffDurations()
	{
		final TreeSet<Integer> ids = bufferSkills();
		if (!PlayerConfig.ENABLE_MODIFY_SKILL_DURATION || (PlayerConfig.SKILL_DURATION_LIST == null))
		{
			return new Check("", false, tr("EnableModifySkillDuration выключен в Player.ini — бафы стандартной длины"));
		}
		final List<Integer> missing = ids.stream().filter(id -> PlayerConfig.SKILL_DURATION_LIST.getOrDefault(id, 0) < BUFF_DURATION).toList();
		return new Check("", missing.isEmpty(), tr("в SkillDurationList ") + PlayerConfig.SKILL_DURATION_LIST.size() + tr(" скиллов") + (missing.isEmpty() ? tr(", все бафы баффера — 3 часа") : tr(", бафы баффера короче 3 часов: ") + missing));
	}

	private static TreeSet<Integer> bufferSkills()
	{
		final TreeSet<Integer> ids = new TreeSet<>();
		for (String type : SchemeBufferTable.getInstance().getSkillTypes())
		{
			ids.addAll(SchemeBufferTable.getInstance().getSkillsIdsByType(type));
		}
		return ids;
	}

	private static Check champions()
	{
		int monsters = 0;
		int blue = 0;
		int red = 0;
		for (WorldObject object : World.getVisibleObjects())
		{
			if ((object instanceof Attackable attackable) && attackable.isMonster())
			{
				monsters++;
				if (attackable.isChampion())
				{
					if (attackable.getChampionTier() == ChampionMonstersConfig.CHAMPION_RED)
					{
						red++;
					}
					else
					{
						blue++;
					}
				}
			}
		}
		if (!ChampionMonstersConfig.CHAMPION_ENABLE)
		{
			return new Check("", false, tr("ChampionEnable выключен в ChampionMonsters.ini"));
		}
		return new Check("", (blue + red) > 0, tr("монстров в мире ") + monsters + tr(", синих ") + blue + tr(", красных ") + red);
	}

	private static Check board()
	{
		final IParseBoardHandler hub = CommunityBoardHandler.getInstance().getHandler("_bbshubbuff");
		final IParseBoardHandler home = CommunityBoardHandler.getInstance().getHandler("_bbshome");
		final boolean ok = (hub != null) && hub.getClass().getSimpleName().equals("L2HubBoard") && CommunityBoardConfig.CUSTOM_CB_ENABLED;
		return new Check("", ok, "L2HubBoard " + ((hub != null) ? tr("зарегистрирована") : tr("не зарегистрирована")) + tr(", главная — ") + ((home != null) ? home.getClass().getSimpleName() : tr("нет")) + ", CustomCommunityBoard " + onOff(CommunityBoardConfig.CUSTOM_CB_ENABLED));
	}

	private static Check voiced()
	{
		final boolean buddy = VoicedCommandHandler.getInstance().getHandler("buddy") != null;
		final boolean hunters = VoicedCommandHandler.getInstance().getHandler("hunters") != null;
		return new Check("", buddy && hunters, ".buddy " + (buddy ? tr("есть") : tr("нет")) + ", .hunters " + (hunters ? tr("есть") : tr("нет")));
	}

	private static Check world()
	{
		// Поручения дня (L2HubWorld.ini) и рейды охотников (PhantomHunters.ini) — общий модуль phantoms/core; выключены в конфиге — не ошибка.
		final boolean daily = VoicedCommandHandler.getInstance().getHandler("daily") != null;
		final boolean raid = VoicedCommandHandler.getInstance().getHandler("raid") != null;
		final boolean dailyOn = L2HubWorldConfig.WORLD_DAILY;
		return new Check("", (daily || !dailyOn) && raid, ".daily " + (daily ? tr("есть") : dailyOn ? tr("нет") : tr("выключены (WorldDaily)")) + ", .raid " + (raid ? tr("есть") : tr("нет")) + tr(", рейды пешек ") + onOff(PhantomHuntersConfig.HUNTER_RAIDS));
	}

	private static Check npcView() throws Exception
	{
		final boolean russian = Files.isRegularFile(NPC_VIEW_DROP) && Files.readString(NPC_VIEW_DROP, StandardCharsets.UTF_8).chars().anyMatch(c -> (c >= 0x0400) && (c <= 0x04FF));
		return new Check("", NpcConfig.ALT_GAME_VIEWNPC && russian, "AltGameViewNpc " + onOff(NpcConfig.ALT_GAME_VIEWNPC) + tr(", окно ") + (russian ? tr("по-русски") : tr("не по-русски")));
	}

	private static Check phantoms()
	{
		int phantoms = 0;
		int hunters = 0;
		int live = 0;
		for (Player player : World.getPlayers())
		{
			if (PhantomManager.getInstance().isPhantom(player))
			{
				phantoms++;
				if (PhantomHunterManager.getInstance().isHunter(player))
				{
					hunters++;
				}
			}
			else
			{
				live++;
			}
		}
		return new Check("", true, tr("фантомов в мире ") + phantoms + tr(", из них пешек ") + hunters + tr(", живых игроков ") + live);
	}

	private static Check seasonalEvents()
	{
		final List<String> active = new ArrayList<>();
		final Set<Quest> seen = new HashSet<>();
		int total = 0;
		for (Map<String, Quest> scripts : List.of(ScriptManager.getInstance().getScripts(), ScriptManager.getInstance().getQuests()))
		{
			for (Quest script : scripts.values())
			{
				if ((script instanceof LongTimeEvent event) && seen.add(script))
				{
					total++;
					if (event.isEventPeriod())
					{
						active.add(script.getName() + tr(" по ") + new SimpleDateFormat("dd.MM.yyyy").format(new java.util.Date(event.getEndDate().getTime() - 1))); // L2Hub 0024: конец окна — начало следующего дня, пишем последний
					}
				}
			}
		}
		return new Check("", true, tr("загружено ") + total + (active.isEmpty() ? tr(", сейчас не идёт ни одно") : tr(", идёт: ") + String.join(", ", active)));
	}
	
	// ---------- L2Hub 0024: моды живого мира — суперчемпион, «Мир сейчас», эльпи, летопись ----------

	private static Properties customIni(String name) throws Exception
	{
		final Properties properties = new Properties();
		final Path path = Paths.get("./config/Custom/" + name);
		if (Files.isRegularFile(path))
		{
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8))
			{
				properties.load(reader);
			}
		}
		return properties;
	}

	private static boolean isTrue(Properties properties, String key, String defaultValue)
	{
		return "true".equalsIgnoreCase(properties.getProperty(key, defaultValue).trim());
	}

	private static Check superChampions() throws Exception
	{
		final Properties config = customIni("ChampionMonsters.ini");
		if (config.getProperty("SuperChampionEnable") == null)
		{
			return new Check("", false, tr("нет ключей SuperChampion* в ChampionMonsters.ini — мод 0020 не наложен"));
		}
		if (!isTrue(config, "ChampionEnable", "False") || !isTrue(config, "SuperChampionEnable", "False"))
		{
			return new Check("", true, tr("выключены (") + (isTrue(config, "ChampionEnable", "False") ? "SuperChampionEnable" : "ChampionEnable") + " = False)");
		}
		final Object alive = Class.forName("org.l2jmobius.gameserver.entity.actor.SuperChampion").getMethod("alive").invoke(null);
		return new Check("", true, tr("вкл, шанс ") + config.getProperty("SuperChampionFrequency", "?").trim() + tr(" %, живых в мире ") + ((alive instanceof java.util.Collection<?> list) ? list.size() : "?"));
	}

	private static Check worldInfo() throws Exception
	{
		if (VoicedCommandHandler.getInstance().getHandler("world") == null)
		{
			return new Check("", false, tr("нет команды .world — мод 0022 не наложен или скрипт L2HubWorldInfo не загрузился"));
		}
		final Path file = Paths.get("./log/L2HubWorld.json");
		if (!Files.isRegularFile(file))
		{
			return new Check("", false, tr(".world есть, но log/L2HubWorld.json не записан"));
		}
		final long age = (System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis()) / 1000;
		return new Check("", age < 180, tr(".world есть, L2HubWorld.json обновлён ") + age + tr(" с назад"));
	}

	private static Check elpies() throws Exception
	{
		if (ScriptManager.getInstance().getScript("Elpies") == null)
		{
			return new Check("", false, tr("нет скрипта Elpies"));
		}
		final Properties config = customIni("L2HubEvents.ini");
		if (config.getProperty("Elpies") == null)
		{
			return new Check("", true, tr("расписания L2Hub нет (ключей Elpies* в L2HubEvents.ini нет) — только командой GM"));
		}
		if (!isTrue(config, "Elpies", "False"))
		{
			return new Check("", true, tr("выключено (Elpies = False в L2HubEvents.ini)"));
		}
		final String pattern = config.getProperty("ElpiesSchedule", "").trim();
		if (pattern.isEmpty())
		{
			return new Check("", true, tr("вкл, расписания нет — только командой GM"));
		}
		final long next = System.currentTimeMillis() + new org.l2jmobius.commons.time.SchedulingPattern(pattern).getDelayToNextFromNow();
		final String when = new SimpleDateFormat("dd.MM HH:mm").format(new java.util.Date(((next + 30000) / 60000) * 60000));
		return new Check("", true, tr("вкл, ") + pattern + tr(", следующий старт ") + when + (isTrue(config, "ElpiesOnlyWithPlayers", "True") ? tr(", только при живом игроке") : ""));
	}

	private static Check chronicle() throws Exception
	{
		if (!Files.isRegularFile(Paths.get("./data/scripts/custom/L2HubChronicle/L2HubChronicle.java")))
		{
			return new Check("", false, tr("нет скрипта L2HubChronicle — мод 0023 не наложен"));
		}
		final Path file = Paths.get("./log/L2HubChronicle.json");
		if (!Files.isRegularFile(file))
		{
			final boolean writable = Files.isWritable(file.toAbsolutePath().getParent());
			return new Check("", writable, tr("записей пока нет, папка log ") + (writable ? tr("доступна для записи") : tr("недоступна для записи!")));
		}
		long entries = 0;
		for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
		{
			if (line.startsWith("{\"time\":"))
			{
				entries++;
			}
		}
		final boolean writable = Files.isWritable(file);
		return new Check("", writable, "log/L2HubChronicle.json " + (writable ? tr("доступен для записи") : tr("только для чтения!")) + tr(", записей ") + entries);
	}

	// ---------- L2Hub 0032: моды малого мира — олимпиада, семь печатей, эпики, фейки в городах ----------

	private static final String[] SEVEN_SIGNS_PERIODS =
	{
		tr("подготовка"),
		tr("соревнование"),
		tr("подсчёт итогов"),
		tr("действие печатей")
	};

	private static Properties ini(String path) throws Exception
	{
		final Properties properties = new Properties();
		final Path file = Paths.get(path);
		if (Files.isRegularFile(file))
		{
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
			{
				properties.load(reader);
			}
		}
		return properties;
	}

	/** Мод малого мира наложен: над изменёнными строками конфига — его пометки «L2Hub (малый мир)» (0025, 0026). */
	private static boolean smallWorldMarks(String config) throws Exception
	{
		final Path path = Paths.get("./config/" + config);
		return Files.isRegularFile(path) && Files.readString(path, StandardCharsets.UTF_8).contains(tr("L2Hub (малый мир)"));
	}

	/** Статическое поле класса сервера; null — такого класса или поля у хроники нет. */
	private static Object staticField(String className, String field)
	{
		try
		{
			return Class.forName(className).getField(field).get(null);
		}
		catch (ReflectiveOperationException e)
		{
			return null;
		}
	}

	/** Метод без аргументов у одиночки сервера (getInstance()). */
	private static Object instanceCall(String className, String method) throws Exception
	{
		final Class<?> type = Class.forName(className);
		return type.getMethod(method).invoke(type.getMethod("getInstance").invoke(null));
	}

	private static String duration(long millis)
	{
		final long minutes = Math.max(0, millis) / 60000;
		return (minutes >= 2880) ? ((minutes / 1440) + tr(" дн. ") + ((minutes / 60) % 24) + tr(" ч")) : ((minutes / 60) + tr(" ч ") + (minutes % 60) + tr(" мин"));
	}

	private static Check olympiad() throws Exception
	{
		if (!smallWorldMarks("Olympiad.ini"))
		{
			return new Check("", false, tr("в Olympiad.ini нет пометок «L2Hub (малый мир)» — мод 0025 не наложен"));
		}
		final String config = "org.l2jmobius.gameserver.config.OlympiadConfig";
		final String olympiad = "org.l2jmobius.gameserver.mechanics.olympiad.Olympiad";
		// У хроник без OlympiadUseCustomPeriodSettings (Classic, Essence) период — сразу OlympiadPeriod.
		final String period = Boolean.FALSE.equals(staticField(config, "OLYMPIAD_USE_CUSTOM_PERIOD_SETTINGS")) ? "MONTH (OlympiadUseCustomPeriodSettings = False)" : String.valueOf(staticField(config, "OLYMPIAD_PERIOD"));
		final String rules = tr("матч, как только записались: по классу ") + staticField(config, "OLYMPIAD_CLASSED") + tr(", без класса ") + staticField(config, "OLYMPIAD_NONCLASSED") + tr("; период героев ") + period;
		if (Boolean.FALSE.equals(staticField(config, "OLYMPIAD_ENABLED")))
		{
			return new Check("", true, tr("выключена (OlympiadEnabled = False в Olympiad.ini); ") + rules);
		}
		final boolean matches = Boolean.TRUE.equals(instanceCall(olympiad, "inCompPeriod"));
		final long end = ((Number) instanceCall(olympiad, "getMillisToOlympiadEnd")).longValue();
		// Период кончился — Mobius считает героев (validation), новый период начнётся после подсчёта.
		final boolean validation = Boolean.TRUE.equals(instanceCall(olympiad, "isOlympiadEnd")) || (end <= 0);
		return new Check("", true, rules + (validation ? tr(", сейчас подсчёт героев") : (tr(", до конца нынешнего ") + duration(end))) + tr("; матчи сейчас ") + (matches ? tr("идут") : tr("не идут")));
	}

	private static Check sevenSigns() throws Exception
	{
		if (!smallWorldMarks("Feature.ini"))
		{
			return new Check("", false, tr("в Feature.ini нет пометок «L2Hub (малый мир)» — мод 0026 не наложен"));
		}
		final String config = "org.l2jmobius.gameserver.config.FeatureConfig";
		final String signs = "org.l2jmobius.gameserver.mechanics.sevensigns.SevenSigns";
		final int period = ((Number) instanceCall(signs, "getCurrentPeriod")).intValue();
		final long change = ((Number) instanceCall(signs, "getMilliToPeriodChange")).longValue();
		return new Check("", true, tr("катакомбы — ") + (Boolean.TRUE.equals(staticField(config, "ALT_SEVENSIGNS_OPEN_CATACUMBS")) ? tr("открыты всем") : tr("по печатям")) + tr(", некрополи — ") + (Boolean.TRUE.equals(staticField(config, "ALT_SEVENSIGNS_OPEN_NECROPOLIS")) ? tr("открыты всем") : tr("по печатям")) + tr(", Фестиваль тьмы — от ") + staticField(config, "ALT_FESTIVAL_MIN_PLAYER") + tr("; сейчас ") + (((period >= 0) && (period < SEVEN_SIGNS_PERIODS.length)) ? SEVEN_SIGNS_PERIODS[period] : (tr("период ") + period)) + tr(", до смены ") + duration(change));
	}

	private static Check epics() throws Exception
	{
		final String config = "org.l2jmobius.gameserver.config.GrandBossConfig";
		final Object enabled = staticField(config, "SMALL_WORLD_EPICS");
		if (enabled == null)
		{
			return new Check("", false, tr("нет SmallWorldEpics в GrandBossConfig — мод 0028 не наложен"));
		}
		final Set<String> alive = new TreeSet<>();
		for (WorldObject object : World.getVisibleObjects())
		{
			if ((object instanceof Attackable boss) && boss.getClass().getSimpleName().equals("GrandBoss") && !boss.isDead())
			{
				alive.add(boss.getName());
			}
		}
		final String bosses = alive.isEmpty() ? tr("живых эпиков в мире нет") : (tr("живы: ") + String.join(", ", alive));
		if (!Boolean.TRUE.equals(enabled))
		{
			return new Check("", true, tr("выключены (SmallWorldEpics = False) — эпики как у Mobius; ") + bosses);
		}
		// Пересчёт GrandBossConfig: загруженный интервал Антараса — SmallWorldEpicsIntervalPercent % от записанного в GrandBoss.ini.
		final int percent = ((Number) staticField(config, "SMALL_WORLD_EPICS_INTERVAL_PERCENT")).intValue();
		final int official = Integer.parseInt(ini("./config/GrandBoss.ini").getProperty("IntervalOfAntharasSpawn", "264").trim());
		final int antharas = ((Number) staticField(config, "ANTHARAS_SPAWN_INTERVAL")).intValue();
		final int expected = Math.max(1, Math.round((official * percent) / 100f));
		return new Check("", antharas == expected, tr("вкл: респаун — ") + percent + tr(" % официального (Антарас — раз в ") + antharas + tr(" ч вместо ") + official + ((antharas == expected) ? "" : (tr(", а должно быть ") + expected + tr(" — пересчёт не сработал"))) + tr("), ожидание Антараса и Валакаса — ") + staticField(config, "ANTHARAS_WAIT_TIME") + tr(" мин, к Белету — от ") + staticField(config, "BELETH_MIN_PLAYERS") + "; " + bosses);
	}

	private static Check townFakes() throws Exception
	{
		final Path roster = Paths.get("./data/L2HubTownFakes.xml");
		if (!Files.isRegularFile(roster))
		{
			return new Check("", false, tr("нет data/L2HubTownFakes.xml — мод 0031 не наложен"));
		}
		if (!isTrue(customIni("FakePlayers.ini"), "EnableFakePlayers", "False"))
		{
			return new Check("", true, tr("выключены (EnableFakePlayers = False в FakePlayers.ini)"));
		}
		final String density = customIni("L2HubTownFakes.ini").getProperty("TownFakesDensity", "100").trim();
		if (density.equals("0"))
		{
			return new Check("", true, tr("выключены (TownFakesDensity = 0 в L2HubTownFakes.ini)"));
		}
		final Set<Integer> ids = new HashSet<>();
		final Matcher matcher = Pattern.compile("npcId=\"(\\d+)\"").matcher(Files.readString(roster, StandardCharsets.UTF_8));
		while (matcher.find())
		{
			ids.add(Integer.parseInt(matcher.group(1)));
		}
		int present = 0;
		for (WorldObject object : World.getVisibleObjects())
		{
			if ((object instanceof org.l2jmobius.gameserver.entity.actor.Npc npc) && ids.contains(npc.getId()))
			{
				present++;
			}
		}
		if ((present == 0) && (ScriptManager.getInstance().getScript("L2HubTownFakes") == null))
		{
			return new Check("", false, tr("скрипт L2HubTownFakes не загрузился — причина в логе сервера"));
		}
		return new Check("", present > 0, tr("в мире ") + present + tr(" из ") + ids.size() + tr(" по расписанию (плотность ") + density + tr(" %; утром, вечером и ночью выходят не все)"));
	}

	// ---------- L2Hub 0032: гробницы, Разлом и мастер дворянства малого мира (0033–0035) ----------

	/** Сколько NPC с этими id сейчас в мире. */
	private static int npcsInWorld(int... ids)
	{
		int count = 0;
		for (WorldObject object : World.getVisibleObjects())
		{
			if (object instanceof org.l2jmobius.gameserver.entity.actor.Npc npc)
			{
				for (int id : ids)
				{
					if (npc.getId() == id)
					{
						count++;
						break;
					}
				}
			}
		}
		return count;
	}

	private static Check sepulchers() throws Exception
	{
		final String config = "org.l2jmobius.gameserver.config.GeneralConfig";
		final Object enabled = staticField(config, "SMALL_WORLD_SEPULCHERS");
		if (enabled == null)
		{
			return new Check("", false, tr("нет SmallWorldSepulchers в GeneralConfig — мод 0033 не наложен"));
		}
		if (ScriptManager.getInstance().getScript("FourSepulchers") == null)
		{
			return new Check("", false, tr("скрипт FourSepulchers не загрузился — причина в логе сервера"));
		}
		final int managers = npcsInWorld(31921, 31922, 31923, 31924);
		final String where = tr("менеджеров гробниц в мире ") + managers + tr(" из 4");
		if (!Boolean.TRUE.equals(enabled))
		{
			return new Check("", managers > 0, tr("выключены (SmallWorldSepulchers = False) — пати от четырёх, как у Mobius; ") + where);
		}
		return new Check("", managers > 0, tr("вкл: пати от ") + staticField(config, "SMALL_WORLD_SEPULCHERS_MIN_PARTY") + tr(", квест 620 и пропуск — только у живых; ") + where);
	}

	private static Check rift() throws Exception
	{
		final String config = "org.l2jmobius.gameserver.config.GeneralConfig";
		final Object enabled = staticField(config, "SMALL_WORLD_RIFT");
		if (enabled == null)
		{
			return new Check("", false, tr("нет SmallWorldRift в GeneralConfig — мод 0035 не наложен"));
		}
		final int posts = npcsInWorld(31488, 31489, 31490, 31491, 31492, 31493);
		final String rules = tr("пати от ") + staticField(config, "RIFT_MIN_PARTY_SIZE") + tr(", вход новичков — ") + staticField(config, "RIFT_ENTER_COST_RECRUIT") + tr(" фрагментов; Rift Post в мире: ") + posts;
		if (!Boolean.TRUE.equals(enabled))
		{
			return new Check("", posts > 0, tr("выключен (SmallWorldRift = False) — фрагменты платит каждый, как у Mobius; ") + rules);
		}
		return new Check("", posts > 0, tr("вкл: фрагменты платят только живые; ") + rules);
	}

	/**
	 * L2Hub 0263: рейд-боссы без уровневых штрафов. Живой РБ (не эпик) на уровень ниже на 20 и выше на 20:
	 * с RaidNoLevelPenalty разница для дропа 0 и проклятия нет, без него — как у Mobius.
	 */
	private static Check raidPenalties() throws Exception
	{
		final Path ini = Paths.get("./config/Custom/EpicLevelAccess.ini");
		if (!Files.isRegularFile(ini))
		{
			return new Check("", false, tr("нет config/Custom/EpicLevelAccess.ini"));
		}
		final Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(ini, StandardCharsets.UTF_8))
		{
			properties.load(reader);
		}
		final boolean epic = Boolean.parseBoolean(properties.getProperty("EpicNoLevelPenalty", "False").trim());
		final boolean raid = Boolean.parseBoolean(properties.getProperty("RaidNoLevelPenalty", "False").trim());
		final String state = tr("эпики — ") + onOff(epic) + tr(", все РБ — ") + onOff(raid);
		RaidBoss boss = null;
		for (RaidBoss candidate : RaidBossSpawnManager.getInstance().getBosses().values())
		{
			// Голем Хаоса (25512) — РБ, но в таблице эпиков RaidLevelAccess.
			if ((candidate != null) && !candidate.isDead() && (candidate.getId() != 25512) && (candidate.getLevel() > 21))
			{
				boss = candidate;
				break;
			}
		}
		if (boss == null)
		{
			return new Check("", true, state + tr("; живого РБ в мире нет, расчёт не проверен"));
		}
		final int low = boss.getLevel() - 20;
		final int diff = RaidLevelAccess.dropLevelDifference(boss, low);
		final boolean curse = RaidLevelAccess.exceedsCurseLevel(boss, boss.getLevel() + 20, 8);
		final boolean ok = raid ? ((diff == 0) && !curse) : ((diff == 20) && curse);
		return new Check("", ok, state + "; " + boss.getName() + " (" + boss.getLevel() + tr("): разница уровней для дропа ") + diff + tr(", проклятие персонажу на 20 выше — ") + (curse ? tr("да") : tr("нет")));
	}
	
	/**
	 * L2Hub 0415: виды свитков заточки в GM-шопе. Классификация находит обычные и благословенные свитки, а в
	 * загруженных списках GM-шопа нет товара, который правило запрещает (при выключенном правиле — разрешено всё).
	 */
	@SuppressWarnings("unchecked")
	private static Check gmShopScrolls() throws Exception
	{
		final Path ini = Paths.get("./config/Custom/GmShopEnchantScrolls.ini");
		if (!Files.isRegularFile(ini))
		{
			return new Check("", false, tr("нет config/Custom/GmShopEnchantScrolls.ini"));
		}
		final Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(ini, StandardCharsets.UTF_8))
		{
			properties.load(reader);
		}
		final boolean enabled = Boolean.parseBoolean(properties.getProperty("GmShopEnchantPolicyEnabled", "False").trim());
		final Map<GmShopEnchantPolicy.Kind, Integer> kinds = new java.util.EnumMap<>(GmShopEnchantPolicy.Kind.class);
		for (EnchantScroll scroll : EnchantItemData.getInstance().getScrolls())
		{
			kinds.merge(GmShopEnchantPolicy.kind(scroll.getId()), 1, Integer::sum);
		}
		final Field field = MultisellData.class.getDeclaredField("_entries");
		field.setAccessible(true);
		final Map<Integer, ListContainer> entries = (Map<Integer, ListContainer>) field.get(MultisellData.getInstance());
		int lists = 0;
		final Set<Integer> banned = new TreeSet<>();
		for (ListContainer list : entries.values())
		{
			if (!GmShopEnchantPolicy.applies(list, null))
			{
				continue;
			}
			lists++;
			for (org.l2jmobius.gameserver.mechanics.multisell.Entry entry : list.getEntries())
			{
				for (Ingredient product : entry.getProducts())
				{
					if (!GmShopEnchantPolicy.allows(product.getItemId()))
					{
						banned.add(product.getItemId());
					}
				}
			}
		}
		final boolean ok = (kinds.getOrDefault(GmShopEnchantPolicy.Kind.NORMAL, 0) > 0) && (kinds.getOrDefault(GmShopEnchantPolicy.Kind.BLESSED, 0) > 0) && (lists > 0) && banned.isEmpty();
		return new Check("", ok, tr("ограничение — ") + onOff(enabled) + tr("; свитков по видам: ") + kinds + tr("; списков GM-шопа ") + lists + (banned.isEmpty() ? tr(", запрещённых товаров в них нет") : tr(", запрещённые товары: ") + banned));
	}
	
	private static String onOff(boolean value)
	{
		return value ? tr("вкл") : tr("выкл");
	}

	private static int count(String text, String needle)
	{
		int n = 0;
		for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + needle.length()))
		{
			n++;
		}
		return n;
	}

	private static void writeReport(List<Check> checks)
	{
		final StringBuilder sb = new StringBuilder();
		sb.append("{\"time\": \"").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\", \"checks\": [");
		for (int i = 0; i < checks.size(); i++)
		{
			final Check check = checks.get(i);
			sb.append(i == 0 ? "\n" : ",\n").append("  {\"name\": ").append(json(check.name())).append(", \"ok\": ").append(check.ok()).append(", \"detail\": ").append(json(check.detail())).append('}');
		}
		sb.append("\n]}\n");
		try
		{
			Files.writeString(REPORT, sb.toString(), StandardCharsets.UTF_8);
		}
		catch (Exception e)
		{
			LOGGER.warning("L2Hub проверка модов: не записать " + REPORT + ": " + e.getMessage());
		}
	}

	private static String json(String value)
	{
		final StringBuilder sb = new StringBuilder("\"");
		for (char c : value.toCharArray())
		{
			switch (c)
			{
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> sb.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
			}
		}
		return sb.append('"').toString();
	}

	private static boolean enabled()
	{
		if (!Files.isRegularFile(CONFIG))
		{
			return true;
		}
		try (Reader reader = Files.newBufferedReader(CONFIG, StandardCharsets.UTF_8))
		{
			final Properties properties = new Properties();
			properties.load(reader);
			return !"false".equalsIgnoreCase(properties.getProperty("Enabled", "True").trim());
		}
		catch (Exception e)
		{
			return true;
		}
	}

	public static void main(String[] args)
	{
		if (enabled())
		{
			new L2HubSelfTest();
		}
	}
}
