package handlers.bypass.communityboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.l2jmobius.commons.threads.ThreadPool;
import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.config.ServerConfig;
import org.l2jmobius.gameserver.config.custom.CommunityBoardConfig;
import org.l2jmobius.gameserver.config.custom.PhantomsConfig;
import org.l2jmobius.gameserver.data.SchemeBufferTable;
import org.l2jmobius.gameserver.data.sql.ClanTable;
import org.l2jmobius.gameserver.data.xml.MultisellData;
import org.l2jmobius.gameserver.data.xml.SkillData;
import org.l2jmobius.gameserver.entity.actor.Creature;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.holders.npc.BuffSkillHolder;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.zone.ZoneId;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;
import org.l2jmobius.gameserver.handler.IVoicedCommandHandler;
import org.l2jmobius.gameserver.handler.VoicedCommandHandler;
import org.l2jmobius.gameserver.managers.phantom.HuntSpotData;
import org.l2jmobius.gameserver.managers.phantom.PhantomClanBoard;
import org.l2jmobius.gameserver.managers.phantom.PhantomEventBoard;
import org.l2jmobius.gameserver.managers.phantom.PhantomBufferSets;
import org.l2jmobius.gameserver.managers.phantom.PhantomHunterUi;
import org.l2jmobius.gameserver.managers.phantom.PhantomLootSell;
import org.l2jmobius.gameserver.managers.phantom.PhantomUi;
import org.l2jmobius.gameserver.mechanics.buylist.BuyListHolder;
import org.l2jmobius.gameserver.mechanics.skill.Skill;
import org.l2jmobius.gameserver.network.SystemMessageId;
import org.l2jmobius.gameserver.network.serverpackets.BuyList;
import org.l2jmobius.gameserver.network.serverpackets.ExBuySellList;
import org.l2jmobius.gameserver.network.serverpackets.ShowBoard;

/**
 * L2Hub: доска Alt+B — баффер, GM-шоп и напарники.
 * <ul>
 * <li>_bbshubbuff [категория] — баффер из SchemeBufferSkills.xml (как городской баффер схем): категории, по одному бафу, наборы воину и магу (FIGHTER_GROUP, MAGE_GROUP), себе или питомцу; хил и снять бафы</li>
 * <li>_bbshubshop [страница] — GM-шоп из страниц NPC GM-шопа (html/merchant/&lt;CommunityShopNpc&gt;*.htm) с переписанными кнопками; мультиселлы — MultisellData.separateAndSendFromBoard</li>
 * <li>_bbshubbuddy [действие имя] — окно напарников ({@link PhantomUi})</li>
 * <li>_bbshubworld — раздел «Мир»: охотники, поручения дня, рейд охотников, мир сейчас ({@link #world})</li>
 * <li>_bbshubhunters [near|all|store] [страница] | go &lt;имя&gt; … — кто из охотников где и телепорт на их спот или к лавке ({@link PhantomHunterUi})</li>
 * <li>раздел «Клан», вкладки {@link #clanTabs}: _bbshubclan … — создание клана ({@link #clan}) и набор в клан ({@link PhantomClanBoard}), _bbshubwars [all|hunters|players] [страница] … — кланы и объявление войны</li>
 * <li>_bbshubspots [от [страница]] | go &lt;номер&gt; &lt;от&gt; &lt;страница&gt; — раздел «Телепорт»: города и полосы уровней, затем список спотов ({@link #spots})</li>
 * <li>_bbshubkits [take &lt;грейд&gt; &lt;броня&gt;] — стартовые наборы ({@link L2HubKits})</li>
 * <li>_bbshubevents [join|cancel &lt;ивент&gt;|medals] — запись на TvT, Deathmatch и CtF ({@link PhantomEventBoard}), обмен медалей ({@link #medals})</li>
 * <li>_bbshubplay — окно автобоя мимо чата ({@link #play})</li>
 * <li>_bbshubfind … — поиск вещи в GM-шопе и по лавкам ({@link L2HubFind})</li>
 * <li>_bbshubraids … — кто из рейд-боссов жив ({@link L2HubRaids})</li>
 * <li>_bbshubkarma [pay …] — снятие кармы за адену ({@link L2HubKarma})</li>
 * <li>_bbshubskills … — выбор уровня изученных навыков ({@link L2HubSkillLevels})</li>
 * <li>_bbshubhelp [run &lt;команда&gt;] — все команды сервера, то же окно у {@code .help} ({@link L2HubHelp})</li>
 * <li>_bbshubyogi … — ивент «Мастер заточки»: правила, награды, покупка и сдача посоха ({@link L2HubYogi})</li>
 * </ul>
 */
public class L2HubBoard implements IParseBoardHandler
{
	// L2Hub: язык наших текстов (tools/l2hub_lang.py): L2HubLanguage в config/Custom/L2HubWorld.ini — ru или en, лаунчер пишет его
	// по языку окна. Строки в коде — по-русски, tr() при en подменяет их английскими из L2HUB_EN; чего там нет — по-русски.
	private static final boolean L2HUB_ENGLISH = l2hubEnglish();
	private static final java.util.Map<String, String> L2HUB_EN = java.util.Map.ofEntries(
		java.util.Map.entry("Баффер", "Buffer"),
		java.util.Map.entry("Фуллбаф мне", "Full buff for me"),
		java.util.Map.entry("Фуллбаф по классу", "Full buff by class"),
		java.util.Map.entry("Воин", "Fighter"),
		java.util.Map.entry("Кинжал", "Dagger"),
		java.util.Map.entry("Лучник", "Archer"),
		java.util.Map.entry("Танк", "Tank"),
		java.util.Map.entry("Маг", "Mage"),
		java.util.Map.entry("Хил, саппорт", "Healer, support"),
		java.util.Map.entry("<br><font color=\"808080\">Баффер выключен в настройках сервера (L2HubTown.ini, TownBuffer).</font>", "<br><font color=\"808080\">The buffer is turned off in the server settings (L2HubTown.ini, TownBuffer).</font>"),
		java.util.Map.entry("GM-шоп", "GM Shop"),
		java.util.Map.entry("<br><font color=\"808080\">GM-шоп выключен в настройках сервера (L2HubTown.ini, TownGmShop).</font>", "<br><font color=\"808080\">The GM Shop is turned off in the server settings (L2HubTown.ini, TownGmShop).</font>"),
		java.util.Map.entry("У тебя нет питомца.", "You have no pet."),
		java.util.Map.entry("Бафы наложены: ", "Buffs applied: "),
		java.util.Map.entry("Такого бафа у баффера нет.", "The buffer has no such buff."),
		java.util.Map.entry("HP, MP и CP восстановлены.", "HP, MP and CP restored."),
		java.util.Map.entry("Бафы сняты.", "Buffs removed."),
		java.util.Map.entry("Воину — всё", "All for a fighter"),
		java.util.Map.entry("Магу — всё", "All for a mage"),
		java.util.Map.entry("Хил", "Heal"),
		java.util.Map.entry("Снять бафы", "Remove buffs"),
		java.util.Map.entry("Питомцу: воин", "Pet: fighter"),
		java.util.Map.entry("Питомцу: маг", "Pet: mage"),
		java.util.Map.entry("</font> — нажми на иконку, чтобы наложить баф", "</font> — click an icon to apply the buff"),
		java.util.Map.entry(" (ниже — питомцу)", " (below — for your pet)"),
		java.util.Map.entry("<br><font color=\"B09878\">Питомцу</font><br1>", "<br><font color=\"B09878\">For your pet</font><br1>"),
		java.util.Map.entry("Себе", "Self"),
		java.util.Map.entry("Питомцу", "Pet"),
		java.util.Map.entry(" питомцу", " to your pet"),
		java.util.Map.entry("С кармой доской пользоваться нельзя.", "You cannot use the board with karma."),
		java.util.Map.entry("Сейчас нельзя: ты в бою, мёртв или на событии.", "Not now: you are in combat, dead or in an event."),
		java.util.Map.entry("Доской можно пользоваться только в мирной зоне.", "The board works only in a peace zone."),
		java.util.Map.entry("Бафы", "Buffs"),
		java.util.Map.entry("Танцы", "Dances"),
		java.util.Map.entry("Песни", "Songs"),
		java.util.Map.entry("Чанты", "Chants"),
		java.util.Map.entry("Особые", "Special"),
		java.util.Map.entry("Резисты", "Resists"),
		java.util.Map.entry("Нет страниц GM-шопа (NPC ", "No GM Shop pages (NPC "),
		java.util.Map.entry("В начало GM-шопа", "GM Shop start"),
		java.util.Map.entry("Напарники", "Companions"),
		java.util.Map.entry("Напарники выключены (EnablePhantoms в Phantoms.ini).", "Companions are turned off (EnablePhantoms in Phantoms.ini)."),
		java.util.Map.entry("Пешки", "Pawns"),
		java.util.Map.entry("Фантомы выключены (EnablePhantoms в Phantoms.ini).", "Phantoms are turned off (EnablePhantoms in Phantoms.ini)."),
		java.util.Map.entry("Создать клан", "Create a clan"),
		java.util.Map.entry("С 10-го уровня. Имя: от 2 до 16 букв и цифр, без пробелов.", "From level 10. Name: 2 to 16 letters and digits, no spaces."),
		java.util.Map.entry("Споты", "Hunting spots"),
		java.util.Map.entry("К телепорту", "Back to Teleport"),
		java.util.Map.entry("Мобы ", "Mobs "),
		java.util.Map.entry("На этих уровнях мест нет.", "No places at these levels."),
		java.util.Map.entry("Место", "Place"),
		java.util.Map.entry("Ур.", "Lv."),
		java.util.Map.entry("Мобов", "Mobs"),
		java.util.Map.entry("Телепорт", "Teleport"),
		java.util.Map.entry("Назад", "Back"),
		java.util.Map.entry("Дальше", "Next"),
		java.util.Map.entry("Пред.", "Prev"),
		java.util.Map.entry("След.", "Next"),
		java.util.Map.entry("Цена телепорта: ", "Teleport price: "),
		java.util.Map.entry("Телепорт доски выключен в настройках сервера (CommunityBoard.ini, CommunityEnableTeleports).", "Board teleport is turned off in the server settings (CommunityBoard.ini, CommunityEnableTeleports)."),
		java.util.Map.entry("Отсюда телепорт не работает.", "Teleport does not work from here."),
		java.util.Map.entry("Не хватает денег на телепорт.", "Not enough money for the teleport."),
		java.util.Map.entry("Клан", "Clan"),
		java.util.Map.entry("Создание и набор", "Create and recruit"),
		java.util.Map.entry("Мир", "World"),
		java.util.Map.entry("Кто где качается и торгует, телепорт к ним.", "Who levels and trades where, teleport to them."),
		java.util.Map.entry("Поручения дня", "Daily tasks"),
		java.util.Map.entry("Задания на сегодня, прогресс, награды и место дня.", "Today's tasks, progress, rewards and the place of the day."),
		java.util.Map.entry("Рейд пешек", "Pawns' raid"),
		java.util.Map.entry("Кто кого собирается бить, где сбор, сколько до боя.", "Who is going to fight whom, where they gather, how long until the fight."),
		java.util.Map.entry("Мир сейчас", "The world now"),
		java.util.Map.entry("Суперчемпионы, сезонные события и расписание ивентов.", "Super champions, seasonal events and the event schedule."),
		java.util.Map.entry("Пока ты записан на ивент или стоишь на арене, из игры не выйти.", "While you are signed up for an event or on its arena, you cannot leave the game."),
		java.util.Map.entry("Ты записан на ивент: из игры не выйти, пока не отменишь запись.", "You are signed up for an event: you cannot leave the game until you cancel the sign-up."),
		java.util.Map.entry("Ты на арене: из игры не выйти, пока не кончится бой.", "You are on the arena: you cannot leave the game until the fight ends."),
		java.util.Map.entry("Медали у тебя: ", "Your medals: "),
		java.util.Map.entry("За 20 минут боя: ", "For 20 minutes of a fight: "),
		java.util.Map.entry(", победителю ", ", the winner gets "),
		java.util.Map.entry(". Падают и с чемпионов.", ". Champions drop them too."),
		java.util.Map.entry("Обмен медалей", "Medal exchange"),
		java.util.Map.entry("Автобой", "Auto-play"),
		java.util.Map.entry("<br><font color=\"808080\">Автобой выключен в настройках сервера (Custom/AutoPlay.ini, EnableAutoPlay).</font>", "<br><font color=\"808080\">Auto-play is turned off in the server settings (Custom/AutoPlay.ini, EnableAutoPlay).</font>"),
		java.util.Map.entry("Стартовые наборы", "Starter kits"),
		java.util.Map.entry("<br><font color=\"808080\">Наборы выключены в настройках сервера (L2HubTown.ini, TownStarterKits).</font>", "<br><font color=\"808080\">Starter kits are turned off in the server settings (L2HubTown.ini, TownStarterKits).</font>"),
		java.util.Map.entry("В инвентаре Item Set Box, твой стартовый набор: открой двойным кликом.", "An Item Set Box with your starter kit is in your inventory: double-click to open."),
		java.util.Map.entry("Набор выдан, он в инвентаре.", "Kit given, it is in your inventory."),
		java.util.Map.entry("Бесплатно, один раз на персонажа на каждый грейд. Внутри оружие по классу, броня на выбор, бижутерия и 1000 сосок.", "Free, once per character for each grade. Inside: a weapon for your class, armor of your choice, jewelry and 1000 shots."),
		java.util.Map.entry("Без грейда", "No grade"),
		java.util.Map.entry("D-грейд", "D grade"),
		java.util.Map.entry("C-грейд", "C grade"),
		java.util.Map.entry("с любого уровня", "from any level"),
		java.util.Map.entry("с ", "from level "),
		java.util.Map.entry("-го уровня", ""),
		java.util.Map.entry("Уже получен", "Already taken"),
		java.util.Map.entry("Рано", "Too early"),
		java.util.Map.entry("Тяжёлая", "Heavy"),
		java.util.Map.entry("Лёгкая", "Light"),
		java.util.Map.entry("Роба", "Robe"),
		java.util.Map.entry("Такого набора нет.", "No such kit."),
		java.util.Map.entry("Этот набор — с ", "This kit is from level "),
		java.util.Map.entry("-го уровня.", "."),
		java.util.Map.entry("Этот набор ты уже получил.", "You already took this kit."),
		java.util.Map.entry("Не хватает места или слишком тяжело: разгрузись и возьми снова.", "Not enough room or too heavy: free up and take it again."),
		java.util.Map.entry("Поиск вещи", "Item search"),
		java.util.Map.entry("Что почём в GM-шопе и кто продаёт в лавках.", "GM shop prices and who sells what in private stores."),
		java.util.Map.entry("GM-шоп выключен в настройках сервера (L2HubTown.ini, TownGmShop).", "The GM shop is off in the server settings (L2HubTown.ini, TownGmShop)."),
		java.util.Map.entry("Вещь", "Item"),
		java.util.Map.entry("Вещь:", "Item:"),
		java.util.Map.entry("Цена", "Price"),
		java.util.Map.entry("Цена за штуку", "Price each"),
		java.util.Map.entry("Раздел", "Section"),
		java.util.Map.entry("Открыть", "Open"),
		java.util.Map.entry("GM-шоп: ", "GM shop: "),
		java.util.Map.entry("Купить", "Buy"),
		java.util.Map.entry("Поискать в лавках", "Look in stores"),
		java.util.Map.entry("Продавец", "Seller"),
		java.util.Map.entry("только всё сразу", "whole lot only"),
		java.util.Map.entry("К лавке", "To store"),
		java.util.Map.entry("На карте", "On map"),
		java.util.Map.entry("Этой лавки уже нет.", "This store is gone."),
		java.util.Map.entry("В GM-шопе", "In GM shop"),
		java.util.Map.entry("В лавках", "In stores"),
		java.util.Map.entry("Название или его часть по-английски, как в базе игры, либо номер вещи.", "Name or a part of it, in English as in the game data, or the item number."),
		java.util.Map.entry("Ищем: ", "Searching: "),
		java.util.Map.entry("Нужно хотя бы две буквы.", "At least two letters, please."),
		java.util.Map.entry("Ничего не нашлось.", "Nothing found."),
		java.util.Map.entry("обмен", "exchange"),
		java.util.Map.entry("Рейд-боссы", "Raid bosses"),
		java.util.Map.entry("Кто жив, кто мёртв, метка на карте.", "Who is alive, who is dead, a mark on the map."),
		java.util.Map.entry("Живых: ", "Alive: "),
		java.util.Map.entry(", мёртвых: ", ", dead: "),
		java.util.Map.entry("Все", "All"),
		java.util.Map.entry("Таких здесь нет.", "None here."),
		java.util.Map.entry("Босс", "Boss"),
		java.util.Map.entry("Статус", "Status"),
		java.util.Map.entry("эпик", "epic"),
		java.util.Map.entry("жив", "alive"),
		java.util.Map.entry("мёртв", "dead"),
		java.util.Map.entry("не появился", "not up"),
		java.util.Map.entry("Место этого босса неизвестно.", "This boss's location is unknown."),
		java.util.Map.entry("Снять карму", "Clear karma"),
		java.util.Map.entry("За адену, счётчик PK не меняется.", "For adena, the PK count stays."),
		java.util.Map.entry("Снятие кармы выключено в настройках сервера (L2HubTown.ini, TownKarmaPrice).", "Clearing karma is off in the server settings (L2HubTown.ini, TownKarmaPrice)."),
		java.util.Map.entry("Кармы нет, доска открыта.", "No karma, the board is open."),
		java.util.Map.entry("Твоя карма: ", "Your karma: "),
		java.util.Map.entry("Очко кармы стоит ", "One karma point costs "),
		java.util.Map.entry(" адены, вся карма — ", " adena, all of it "),
		java.util.Map.entry(" адены.", " adena."),
		java.util.Map.entry("У тебя: ", "You have: "),
		java.util.Map.entry("Снять всю", "Clear all"),
		java.util.Map.entry("Сколько очков:", "Points:"),
		java.util.Map.entry("Снять", "Clear"),
		java.util.Map.entry("С кармой остальная доска закрыта. Счётчик PK не меняется.", "With karma the rest of the board is closed. The PK count stays."),
		java.util.Map.entry("С проклятым оружием карма не снимается.", "Karma cannot be cleared with a cursed weapon."),
		java.util.Map.entry("Уровни навыков", "Skill levels"),
		java.util.Map.entry("Вернуть ранее изученный уровень навыка.", "Go back to an earlier learned skill level."),
		java.util.Map.entry("Неверная команда.", "Invalid command."),
		java.util.Map.entry("Неверный номер навыка или уровня.", "Invalid skill or level number."),
		java.util.Map.entry("Можно вернуть ранее изученный уровень навыка. У основной профессии и каждого саба свой выбор.", "You can go back to an earlier learned skill level. The main class and each subclass keep their own choice."),
		java.util.Map.entry("Выбор держится после входа и автоизучения. Откаты не сбрасываются, заточенные навыки не меняются.", "The choice survives relogin and auto-learn. Cooldowns are not reset, enchanted skills are not changed."),
		java.util.Map.entry("Новый выбор выключен в настройках сервера (SkillLevelSelection.ini). Сохранённый можно снять.", "New choices are off in the server settings (SkillLevelSelection.ini). A saved one can be cleared."),
		java.util.Map.entry("Нет классовых навыков, у которых можно выбрать уровень.", "No class skills with a level to choose."),
		java.util.Map.entry("ур. ", "lv. "),
		java.util.Map.entry("выбран", "chosen"),
		java.util.Map.entry("Выбрать уровень", "Choose level"),
		java.util.Map.entry("Такого изученного классового навыка нет.", "No such learned class skill."),
		java.util.Map.entry("Снять выбор", "Clear choice"),
		java.util.Map.entry("Сейчас уровень ", "Current level "),
		java.util.Map.entry("Заточенный или временный навык здесь не меняется.", "An enchanted or temporary skill is not changed here."),
		java.util.Map.entry("Уровень:", "Level:"),
		java.util.Map.entry("Выбрать", "Choose"),
		java.util.Map.entry("Выбран уровень ", "Chosen level "),
		java.util.Map.entry(", изучен до ", ", learned up to "),
		java.util.Map.entry("К списку навыков", "Back to skills"),
		java.util.Map.entry("Готово.", "Done."),
		java.util.Map.entry("Этот уровень уже выбран.", "This level is already chosen."),
		java.util.Map.entry("Выбор уровня навыков выключен в настройках сервера.", "Skill level choice is off in the server settings."),
		java.util.Map.entry("Менять уровень можно вне боя, каста, ивентов, дуэли, лавки, трансформации и Олимпиады.", "The level can be changed outside combat, casting, events, duels, private stores, transformation and the Olympiad."),
		java.util.Map.entry("Этот уровень недоступен или ещё не изучен.", "This level is unavailable or not learned yet."),
		java.util.Map.entry("Сначала дождись отката навыка: смена уровня откат не сбрасывает.", "Wait for the skill cooldown first: changing the level does not reset it."),
		java.util.Map.entry("Не удалось сохранить выбор, попробуй позже.", "Could not save the choice, try again later."),
		java.util.Map.entry("Команды", "Commands"),
		java.util.Map.entry("Команды пишутся в чат с точкой: .play, .help. Кнопка «Выполнить» делает то же без чата.", "Type commands in chat with a dot: .play, .help. The Run button does the same without chat."),
		java.util.Map.entry("Выполнить", "Run"),
		java.util.Map.entry("Бой", "Combat"),
		java.util.Map.entry("окно автобоя: настройки, пуск и стоп. Ярлык «Автобой» на панели — то же одной кнопкой", "auto-play window: settings, start, stop. The AutoPlay shortcut on your bar does the same"),
		java.util.Map.entry("автопоты: какие банки и с какого процента", "auto potions: which potions and at what percent"),
		java.util.Map.entry("включить автопоты (.apoff — выключить)", "turn auto potions on (.apoff — off)"),
		java.util.Map.entry("не получать опыт (.expon — снова получать)", "stop gaining XP (.expon — gain it again)"),
		java.util.Map.entry("Ивенты и мир", "Events and world"),
		java.util.Map.entry("ивенты, поручения, кошелёк и магазин коинов", "events, tasks, wallet and Coin shop"),
		java.util.Map.entry("поручения дня (.weekly — недели)", "daily tasks (.weekly — weekly ones)"),
		java.util.Map.entry("рейд охотников: кого бьют, где сбор (.raid join — в пати)", "hunters' raid: target, meeting point (.raid join — join party)"),
		java.util.Map.entry("охотники идут в Камалоку (.kama join — в пати)", "hunters go to Kamaloka (.kama join — join party)"),
		java.util.Map.entry("охотники идут в Rift (.rift join — в пати)", "hunters go to the Rift (.rift join — join party)"),
		java.util.Map.entry("кто из охотников где, телепорт к ним", "where the hunters are, teleport to them"),
		java.util.Map.entry("кланы охотников и кто набирает", "hunter clans and who is recruiting"),
		java.util.Map.entry("сколько людей в игре", "players online"),
		java.util.Map.entry("уровень Хеллбаунда", "Hellbound level"),
		java.util.Map.entry("Персонаж", "Character"),
		java.util.Map.entry("напарники: позвать, отпустить, настроить", "companions: call, dismiss, set up"),
		java.util.Map.entry("оставить лавку или крафт в офлайне", "keep your store or workshop offline"),
		java.util.Map.entry("оставить автобой в офлайне", "keep auto-play running offline"),
		java.util.Map.entry("адена в слитки и обратно (.deposit, .withdraw)", "adena to Gold Bars and back (.deposit, .withdraw)"),
		java.util.Map.entry("язык сервера", "server language"),
		java.util.Map.entry("срок премиума", "premium time left"),
		java.util.Map.entry("сменить пароль учётки", "change account password"),
		java.util.Map.entry("свадьба: .engage, .gotolove, .divorce", "wedding: .engage, .gotolove, .divorce"),
		java.util.Map.entry("Клиент", "Client"),
		java.util.Map.entry("выбраться, если застрял в текстурах", "get free if you are stuck in terrain"),
		java.util.Map.entry("поиск пати (Alt+P на этом клиенте не привязан)", "party matching (Alt+P is not bound on this client)"),
		java.util.Map.entry("где ты: координаты", "your coordinates"),
		java.util.Map.entry("игровое время", "game time"),
		java.util.Map.entry("откаты инстансов", "instance cooldowns"),
		java.util.Map.entry("панель GM", "GM panel"),
		java.util.Map.entry(".banchat <ник> [мин]", ".banchat <name> [min]"),
		java.util.Map.entry("запрет чата (.unbanchat — снять)", "chat ban (.unbanchat — lift it)"),
		java.util.Map.entry("распустить все кланы охотников", "disband all hunter clans"),
		java.util.Map.entry("Остальное — кнопками слева: баффер, GM-шоп, телепорт, ивенты.", "Everything else is on the left: buffer, GM Shop, teleport, events."),
		java.util.Map.entry("Мастер заточки", "Master of Enchanting"),
		java.util.Map.entry("Точи посох Yogi и сдавай за награду. До ", "Enchant the Yogi staff, trade it in for a reward. Until "),
		java.util.Map.entry("Ивент «Мастер заточки» сейчас не идёт: окно — MasterOfEnchanting в L2HubEvents.ini.", "Master of Enchanting is not running now: its dates are MasterOfEnchanting in L2HubEvents.ini."),
		java.util.Map.entry("Ивенты", "Events"),
		java.util.Map.entry("1. Купи посох Yogi и свитки Yogi (свитки ещё падают с мобов).<br1>2. Точи посох свитками: до +3 безопасно, дальше на неудаче посох сгорает.<br1>3. Надень посох и нажми «Сдать посох»: награда по заточке, посох забирают. Можно купить новый и заново.", "1. Buy a Yogi staff and Yogi scrolls (scrolls also drop from monsters).<br1>2. Enchant the staff with the scrolls: safe up to +3, then a failure destroys the staff.<br1>3. Equip the staff and press \"Turn in staff\": the reward depends on the enchant, the staff is taken. You can buy a new one and repeat."),
		java.util.Map.entry("Ивент идёт до ", "The event runs until "),
		java.util.Map.entry(". Мастера Yogi стоят в городах, у них то же самое.", ". Master Yogi stands in the towns and offers the same."),
		java.util.Map.entry("Твой посох: ", "Your staff: "),
		java.util.Map.entry("нет", "none"),
		java.util.Map.entry(", надет", ", equipped"),
		java.util.Map.entry(", не надет — надень перед сдачей", ", not equipped — equip it first"),
		java.util.Map.entry(". Сдашь сейчас — ", ". Turn in now: "),
		java.util.Map.entry("Свитков Yogi: ", "Yogi scrolls: "),
		java.util.Map.entry(", адены: ", ", adena: "),
		java.util.Map.entry("Посох — ", "Staff — "),
		java.util.Map.entry("1 свиток — ", "1 scroll — "),
		java.util.Map.entry("10 свитков — ", "10 scrolls — "),
		java.util.Map.entry("24 свитка — ", "24 scrolls — "),
		java.util.Map.entry("Сдать посох", "Turn in staff"),
		java.util.Map.entry("Обновить", "Refresh"),
		java.util.Map.entry("24 свитка — раз в 6 часов и только персонажам, созданным до начала ивента (", "24 scrolls: once per 6 hours, only for characters created before the event ("),
		java.util.Map.entry("Награды за заточку посоха", "Rewards by staff enchant level"),
		java.util.Map.entry("Ниже +4 Yogi посох не примет. Предел заточки на этом сервере: +", "Yogi does not take a staff below +4. Enchant limit on this server: +"),
		java.util.Map.entry(", серое выше него не достать.", ", grey ones are out of reach."),
		java.util.Map.entry("не примет, нужно от +4", "not accepted, needs +4"),
		java.util.Map.entry("Посох Yogi куплен. Надень его и точи свитками Yogi.", "Yogi staff bought. Equip it and enchant it with Yogi scrolls."),
		java.util.Map.entry("Посох у тебя уже есть: сначала сдай его.", "You already have a staff: turn it in first."),
		java.util.Map.entry("Не хватает адены: посох стоит ", "Not enough adena: the staff costs "),
		java.util.Map.entry("Куплено свитков Yogi: ", "Yogi scrolls bought: "),
		java.util.Map.entry("Не хватает адены: нужно ", "Not enough adena: you need "),
		java.util.Map.entry("24 свитка продают только персонажам, созданным до начала ивента. Бери по 1 или 10.", "24 scrolls are only for characters created before the event. Buy 1 or 10."),
		java.util.Map.entry("Куплено 24 свитка Yogi. Следующие — через 6 часов.", "24 Yogi scrolls bought. The next 24 in 6 hours."),
		java.util.Map.entry("24 свитка ещё рано: сколько ждать — в системном чате.", "Too early for 24 scrolls: the wait time is in the system chat."),
		java.util.Map.entry("Yogi забрал посох +", "Yogi took the staff +"),
		java.util.Map.entry(" и выдал: ", " and gave you: "),
		java.util.Map.entry(". Награда — в сумке.", ". Check your inventory."),
		java.util.Map.entry("Посоха нет: купи его здесь же.", "No staff: buy one right here."),
		java.util.Map.entry("Надень посох Yogi, потом сдавай.", "Equip the Yogi staff, then turn it in."),
		java.util.Map.entry("Нужна заточка от +4, сейчас +", "Needs +4 or higher, now +"),
		java.util.Map.entry(" млн", "M"),
		java.util.Map.entry(" тыс.", "K"),
		java.util.Map.entry("фейерверки", "fireworks"),
		java.util.Map.entry("шляпа тени", "shadow hat"),
		java.util.Map.entry("свитки заточки D", "enchant scrolls (D)"),
		java.util.Map.entry("свитки заточки C", "enchant scrolls (C)"),
		java.util.Map.entry("свиток заточки брони B", "Enchant Armor scroll (B)"),
		java.util.Map.entry("свиток заточки оружия A", "Enchant Weapon scroll (A)"),
		java.util.Map.entry("ивентовая шляпа", "event hat"),
		java.util.Map.entry("сундук S-бижутерии", "S-grade jewelry chest"),
		java.util.Map.entry("топовый камень жизни 76", "top-grade life stone 76"),
		java.util.Map.entry("свиток заточки оружия S", "Enchant Weapon scroll (S)"),
		java.util.Map.entry("сундук S-брони", "S-grade armor chest"),
		java.util.Map.entry("сундук S-оружия", "S-grade weapon chest"),
		java.util.Map.entry("кристалл души 14-й ступени", "soul crystal stage 14"),
		java.util.Map.entry("камни жизни 76 и кристалл души 14", "life stones 76 + soul crystal 14"),
		java.util.Map.entry("сундук брони S80", "S80 armor chest"),
		java.util.Map.entry("сундук оружия S80", "S80 weapon chest"));
	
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
	
	static String tr(String text)
	{
		return L2HUB_ENGLISH ? L2HUB_EN.getOrDefault(text, text) : text;
	}
	
	private static final String NAVIGATION_PATH = "data/html/CommunityBoard/Custom/navigation.html";
	private static final String TELEPORT_PATH = "data/html/CommunityBoard/Custom/gatekeeper/main.html";
	private static final String BUFF = "_bbshubbuff";
	private static final String[][] ROLES =
	{
		{ "fighter", "Воин" },
		{ "dagger", "Кинжал" },
		{ "archer", "Лучник" },
		{ "tank", "Танк" },
		{ "mage", "Маг" },
		{ "healer", "Хил, саппорт" }
	};
	private static final String SHOP = "_bbshubshop";
	private static final String BUDDY = "_bbshubbuddy";
	private static final String HUNTERS = "_bbshubhunters";
	private static final String CLAN_WARS = "_bbshubwars";
	private static final String CLAN_RECRUIT = "_bbshubclan";
	private static final String EVENTS = "_bbshubevents";
	private static final int MEDAL_SHOP = 90003000;
	private static final String SPOTS = "_bbshubspots";
	static final String WORLD = "_bbshubworld"; // и кнопка «Назад» страниц раздела (L2HubRaids)
	private static final String PLAY = "_bbshubplay";
	private static final int SPOT_PAGE = 10;
	private static final int[] SPOT_BANDS =
	{
		1,
		10,
		20,
		30,
		40,
		50,
		60,
		70,
		80
	};
	// В имени спота сторона света по-русски (COMPASS в tools/fake_players.py); длинные раньше коротких.
	private static final String[][] COMPASS_EN =
	{
		{ "юго-восток", "south-east" },
		{ "юго-запад", "south-west" },
		{ "северо-запад", "north-west" },
		{ "северо-восток", "north-east" },
		{ "восток", "east" },
		{ "запад", "west" },
		{ "север", "north" },
		{ "юг", "south" }
	};
	private static final String[] COMMANDS =
	{
		BUFF,
		SHOP,
		BUDDY,
		HUNTERS,
		CLAN_WARS,
		CLAN_RECRUIT,
		EVENTS,
		SPOTS,
		"_bbshubfarm",
		WORLD,
		PLAY,
		L2HubKits.COMMAND,
		L2HubFind.COMMAND,
		L2HubRaids.COMMAND,
		L2HubGazette.COMMAND,
		L2HubRecent.COMMAND,
		L2HubKarma.COMMAND,
		L2HubSkillLevels.COMMAND,
		L2HubHelp.COMMAND,
		L2HubYogi.COMMAND
	};

	static
	{
		// .help: свой обработчик рядом с доской, MasterHandler не трогаем — его правит и модуль фантомов.
		VoicedCommandHandler.getInstance().registerHandler(new handlers.chat.commands.voiced.Help());
	}

	private static final Pattern NPC_CHAT = Pattern.compile("bypass (?:-h )?npc_%objectId%_Chat (\\d+)");
	private static final Pattern NPC_MULTISELL = Pattern.compile("bypass (?:-h )?npc_%objectId%_multisell (\\d+)");
	private static final Pattern BODY = Pattern.compile("(?is)<body[^>]*>(.*)</body>");
	private static final Pattern TITLE = Pattern.compile("(?is)<title>.*?</title>");
	private static final int ICONS_PER_ROW = 10;

	@Override
	public String[] getCommandList()
	{
		return COMMANDS;
	}

	@Override
	public boolean onCommand(String command, Player player)
	{
		final String[] args = command.strip().split("\\s+");
		final String html;
		if (args[0].equalsIgnoreCase(BUFF))
		{
			html = townOn("TownBuffer") ? buffer(player, args) : page(player, tr("Баффер"), tr("<br><font color=\"808080\">Баффер выключен в настройках сервера (L2HubTown.ini, TownBuffer).</font>"));
		}
		else if (args[0].equalsIgnoreCase(SHOP))
		{
			html = townOn("TownGmShop") ? shop(player, args) : page(player, tr("GM-шоп"), tr("<br><font color=\"808080\">GM-шоп выключен в настройках сервера (L2HubTown.ini, TownGmShop).</font>"));
		}
		else if (args[0].equalsIgnoreCase(BUDDY))
		{
			html = buddy(player, args);
		}
		else if (args[0].equalsIgnoreCase(HUNTERS))
		{
			html = hunters(player, args);
		}
		else if (args[0].equalsIgnoreCase(CLAN_WARS))
		{
			html = page(player, tr("Клан"), clanTabs(CLAN_WARS) + (canUse(player) ? PhantomClanBoard.getInstance().wars(player, args) : PhantomClanBoard.busy()));
		}
		else if (args[0].equalsIgnoreCase(CLAN_RECRUIT))
		{
			html = page(player, tr("Клан"), clanTabs(CLAN_RECRUIT) + clan(player, args));
		}
		else if (args[0].equalsIgnoreCase("_bbshubfarm"))
		{
			html = page(player, tr("Телепорт"), org.l2jmobius.gameserver.managers.world.X10World.farmSpots(player, args));
		}
		else if (args[0].equalsIgnoreCase(SPOTS))
		{
			html = spots(player, args);
		}
		else if (args[0].equalsIgnoreCase(WORLD))
		{
			html = world(player);
		}
		else if (args[0].equalsIgnoreCase(PLAY))
		{
			html = play(player);
		}
		else if (args[0].equalsIgnoreCase(L2HubKits.COMMAND))
		{
			html = page(player, tr("Стартовые наборы"), townOn(L2HubKits.KEY) ? L2HubKits.content(player, args) : tr("<br><font color=\"808080\">Наборы выключены в настройках сервера (L2HubTown.ini, TownStarterKits).</font>"));
		}
		else if (args[0].equalsIgnoreCase(L2HubFind.COMMAND))
		{
			final String found = L2HubFind.content(player, args);
			html = found != null ? page(player, tr("Поиск вещи"), found) : null; // улетел к лавке — доска закрыта
		}
		else if (args[0].equalsIgnoreCase(L2HubRecent.COMMAND))
		{
			if (!CommunityBoardConfig.COMMUNITYBOARD_ENABLE_RECENT)
			{
				return false;
			}
			html = page(player, L2HUB_ENGLISH ? "Played together" : "Недавно играли вместе", L2HubRecent.content(player, args, L2HUB_ENGLISH));
		}
		else if (args[0].equalsIgnoreCase(L2HubGazette.COMMAND))
		{
			if (!CommunityBoardConfig.COMMUNITYBOARD_ENABLE_GAZETTE)
			{
				return false;
			}
			html = page(player, L2HUB_ENGLISH ? "Aden Herald" : "Вестник Адена",
				L2HubGazette.content(custom.L2HubChronicle.L2HubChronicle.newspaper(), args, L2HUB_ENGLISH, java.time.LocalDate.now()));
		}
		else if (args[0].equalsIgnoreCase(L2HubRaids.COMMAND))
		{
			html = page(player, tr("Рейд-боссы"), L2HubRaids.content(player, args));
		}
		else if (args[0].equalsIgnoreCase(L2HubKarma.COMMAND))
		{
			html = page(player, tr("Снять карму"), L2HubKarma.content(player, args));
		}
		else if (args[0].equalsIgnoreCase(L2HubSkillLevels.COMMAND))
		{
			html = page(player, tr("Уровни навыков"), L2HubSkillLevels.content(player, args));
		}
		else if (args[0].equalsIgnoreCase(L2HubHelp.COMMAND))
		{
			final String commands = L2HubHelp.content(player, args);
			html = commands != null ? page(player, tr("Команды"), commands) : null; // команда выполнена — доска закрыта
		}
		else if (args[0].equalsIgnoreCase(L2HubYogi.COMMAND))
		{
			html = page(player, tr("Мастер заточки"), L2HubYogi.content(player, args));
		}
		else if (args[0].equalsIgnoreCase(EVENTS))
		{
			if ((args.length > 1) && args[1].equalsIgnoreCase("medals") && canUse(player))
			{
				// L2Hub x10: медали сами превращаются в коины, их товары — в магазине за коины.
				if (org.l2jmobius.gameserver.managers.world.X10World.enabled())
				{
					org.l2jmobius.gameserver.managers.world.X10World.openShop(player, "enhance");
				}
				else
				{
					MultisellData.getInstance().separateAndSendFromBoard(MEDAL_SHOP, player);
				}
			}
			html = page(player, PhantomEventBoard.title(), canOpen(player) ? PhantomEventBoard.getInstance().page(player, args) + ((args.length > 1 && java.util.Set.of("legacy", "join", "cancel", "medals").contains(args[1])) ? medals(player) : "") + L2HubYogi.card(player) + eventLogoutNote(player) : PhantomClanBoard.busy());
		}
		else
		{
			return false;
		}

		if (html != null)
		{
			CommunityBoardHandler.separateAndSend(html, player);
		}
		return false;
	}

	/**
	 * Медали за ивенты (docs/PHANTOMS.md, 4.115): сколько есть, за что дают и кнопка обмена.
	 * @param player кто смотрит страницу ивентов
	 * @return строка для страницы; пусто, если медали выключены
	 */
	private static String medals(Player player)
	{
		final int plain = custom.L2HubPvpEvents.L2HubPvpEvents.boardMedals(custom.L2HubPvpEvents.L2HubPvpEvents.tvt("TvTFightMinutes", 7, 1, 120), false);
		if (plain <= 0)
		{
			return "";
		}
		if (org.l2jmobius.gameserver.managers.world.X10World.enabled())
		{
			final int rate = org.l2jmobius.gameserver.managers.world.X10World.MEDAL_COINS;
			final boolean en = "en".equals(org.l2jmobius.gameserver.config.custom.L2HubWorldConfig.LANGUAGE);
			final int winner = custom.L2HubPvpEvents.L2HubPvpEvents.boardMedals(custom.L2HubPvpEvents.L2HubPvpEvents.tvt("TvTFightMinutes", 7, 1, 120), true);
			return "<br><br>" + (en ? "A full PvP fight pays " + (plain * rate) + " Coins, the winner " + (winner * rate) + ". Coins go straight to your wallet; champions drop Coins too." : "За полный PvP-бой: " + (plain * rate) + " коинов, победителю " + (winner * rate) + ". Коины сразу в кошельке; чемпионы тоже роняют коины.") + "<br1>" + button(en ? "Coin shop" : "Магазин за коины", EVENTS + " medals", 150);
		}
		return "<br><br>" + tr("Медали у тебя: ") + "<font color=\"LEVEL\">" + player.getInventory().getInventoryItemCount(custom.L2HubPvpEvents.L2HubPvpEvents.MEDAL_ITEM, -1) + "</font><br1>" + ("en".equals(org.l2jmobius.gameserver.config.custom.L2HubWorldConfig.LANGUAGE) ? "For a full PvP fight: " : "За полный PvP-бой: ") + plain + tr(", победителю ") + custom.L2HubPvpEvents.L2HubPvpEvents.boardMedals(custom.L2HubPvpEvents.L2HubPvpEvents.tvt("TvTFightMinutes", 7, 1, 120), true) + tr(". Падают и с чемпионов.") + "<br1>" + button(tr("Обмен медалей"), EVENTS + " medals", 150);
	}

	/**
	 * Запрет Mobius: записанного на ивент и стоящего на арене сервер не выпускает из игры ({@code Player.canLogout}, «A superior power doesn't allow you to leave»).
	 * @param player кто смотрит страницу ивентов
	 * @return строка в конец страницы: жёлтая, если запрет уже действует
	 */
	public static String eventLogoutNote(Player player)
	{
		if (player.isOnEvent())
		{
			return "<br><br><font color=\"LEVEL\">" + tr("Ты на арене: из игры не выйти, пока не кончится бой.") + "</font>";
		}
		if (player.isRegisteredOnEvent())
		{
			return "<br><br><font color=\"LEVEL\">" + tr("Ты записан на ивент: из игры не выйти, пока не отменишь запись.") + "</font>";
		}
		return "<br><br><font color=\"909090\">" + tr("Пока ты записан на ивент или стоишь на арене, из игры не выйти.") + "</font>";
	}

	/**
	 * Окно автобоя кнопкой доски. Команда {@code .play} идёт через чат, и антиспам клиента может её не пропустить; кнопка до чата не доходит.
	 * @param player кто нажал
	 * Окно автобоя — обычное окно NPC, а клиент после кнопки доски ждёт от доски новой страницы и, не дождавшись, перестаёт
	 * реагировать на её кнопки. Поэтому доска закрывается, как перед телепортом; Alt+B откроет её заново.
	 * @return страница доски, если автобой выключен; иначе {@code null}: доска закрыта, открыто окно автобоя
	 */
	public static String play(Player player)
	{
		final IVoicedCommandHandler handler = VoicedCommandHandler.getInstance().getHandler("play");
		if (handler == null)
		{
			return page(player, tr("Автобой"), tr("<br><font color=\"808080\">Автобой выключен в настройках сервера (Custom/AutoPlay.ini, EnableAutoPlay).</font>"));
		}
		player.sendPacket(new ShowBoard());
		handler.onCommand("play", player, null);
		return null;
	}

	/**
	 * Выключатели городских NPC (config/Custom/L2HubTown.ini, мод 0018): баффер и GM-шоп доски выключаются вместе с NPC у гейткиперов.
	 * @param key TownBuffer или TownGmShop
	 * @return включено (нет файла или ключа — включено)
	 */
	static boolean townOn(String key)
	{
		return !"false".equalsIgnoreCase(townValue(key, "True"));
	}

	/**
	 * @param key числовой ключ config/Custom/L2HubTown.ini
	 * @param fallback нет файла, ключа или в ключе не число
	 * @return значение
	 */
	static int townInt(String key, int fallback)
	{
		try
		{
			return Integer.parseInt(townValue(key, String.valueOf(fallback)));
		}
		catch (NumberFormatException e)
		{
			return fallback;
		}
	}

	private static String townValue(String key, String fallback)
	{
		final java.io.File file = new java.io.File("./config/Custom/L2HubTown.ini");
		if (!file.isFile())
		{
			return fallback;
		}
		try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(file.toPath(), java.nio.charset.StandardCharsets.UTF_8))
		{
			final java.util.Properties properties = new java.util.Properties();
			properties.load(reader);
			return properties.getProperty(key, fallback).trim();
		}
		catch (Exception e)
		{
			return fallback;
		}
	}

	// ---------- Баффер ----------

	/**
	 * _bbshubbuff [категория] [pet] | set auto|fighter|dagger|archer|tank|mage|healer [pet] | one &lt;id&gt; &lt;категория&gt; [pet] | heal &lt;категория&gt; [pet] | cancel &lt;категория&gt; [pet] | schemes, scheme_* — свои наборы ({@link PhantomBufferSets})
	 * Последнее слово pet — страница для питомца: ряд «Себе | Питомцу», одна сетка иконок и наборы — на питомца.
	 */
	private static String buffer(Player player, String[] args)
	{
		final SchemeBufferTable table = SchemeBufferTable.getInstance();
		final List<String> types = table.getSkillTypes();
		String category = types.isEmpty() ? "" : types.get(0);
		final String action = args.length > 1 ? args[1].toLowerCase() : "";
		// L2Hub: последнее слово pet — страница для питомца; держится при смене категории, хиле и снятии бафов
		final boolean forPet = (args.length > 2) && args[args.length - 1].equalsIgnoreCase("pet");
		if (action.equals("schemes") || action.startsWith("scheme_"))
		{
			return page(player, PhantomBufferSets.title(), PhantomBufferSets.handle(player, args, !action.equals("scheme_cast") || canUse(player), player.getSummon()));
		}
		switch (action)
		{
			case "set":
			{
				if (canUse(player))
				{
					final boolean pet = (args.length > 3) && args[3].equalsIgnoreCase("pet");
					final String group = roleGroup(player, args.length > 2 ? args[2] : "auto");
					final Creature target = pet ? player.getSummon() : player;
					if (target == null)
					{
						player.sendMessage(tr("У тебя нет питомца."));
					}
					else
					{
						int count = 0;
						for (int skillId : table.getSkillsIdsByType(group))
						{
							if (apply(player, target, table.getAvailableBuff(group, skillId)))
							{
								count++;
							}
						}
						player.sendMessage(tr("Бафы наложены: ") + count + ".");
					}
				}
				break;
			}
			case "one":
			{
				category = args.length > 3 ? args[3] : category;
				if (canUse(player) && (args.length > 2))
				{
					final boolean pet = (args.length > 4) && args[4].equalsIgnoreCase("pet");
					final Creature target = pet ? player.getSummon() : player;
					final BuffSkillHolder holder = table.getAvailableBuff(category, parseInt(args[2]));
					if (target == null)
					{
						player.sendMessage(tr("У тебя нет питомца."));
					}
					else if ((holder == null) || !table.getSkillsIdsByType(category).contains(holder.getId()))
					{
						player.sendMessage(tr("Такого бафа у баффера нет."));
					}
					else if (pay(player, holder.getPrice()))
					{
						apply(player, target, holder);
					}
				}
				break;
			}
			case "heal":
			{
				category = args.length > 2 ? args[2] : category;
				if (canUse(player))
				{
					player.setCurrentHpMp(player.getMaxHp(), player.getMaxMp());
					player.setCurrentCp(player.getMaxCp());
					if (player.hasSummon())
					{
						player.getSummon().setCurrentHpMp(player.getSummon().getMaxHp(), player.getSummon().getMaxMp());
					}
					player.sendMessage(tr("HP, MP и CP восстановлены."));
				}
				break;
			}
			case "cancel":
			{
				category = args.length > 2 ? args[2] : category;
				if (canUse(player))
				{
					player.getEffectList().stopAllBuffs(true, false);
					player.getEffectList().stopAllDances(true);
					player.sendMessage(tr("Бафы сняты."));
				}
				break;
			}
			default:
			{
				if (args.length > 1)
				{
					category = args[1];
				}
				break;
			}
		}
		return page(player, tr("Баффер"), bufferContent(player, table, types, category, forPet && player.hasSummon()));
	}

	/**
	 * @return набор баффера из SchemeBufferSkills.xml: роль с кнопки, а auto — по классу персонажа
	 */
	private static String roleGroup(Player player, String role)
	{
		final String wanted = role.equalsIgnoreCase("auto") ? PhantomBufferSets.classRole(player) : role.toUpperCase();
		for (String[] known : ROLES)
		{
			if (known[0].equalsIgnoreCase(wanted))
			{
				return "ROLE_" + wanted + "_GROUP";
			}
		}
		return "ROLE_FIGHTER_GROUP";
	}

	private static String bufferContent(Player player, SchemeBufferTable table, List<String> types, String category)
	{
		return bufferContent(player, table, types, category, false); // так страницу берёт ночная самопроверка (L2HubNightTest, рефлексией)
	}

	private static String bufferContent(Player player, SchemeBufferTable table, List<String> types, String category, boolean pet)
	{
		// L2Hub: с питомцем — одна сетка иконок для выбранной цели и ряд «Себе | Питомцу» вместо второй сетки «Питомцу»: с ней
		// страница вырастала выше окна доски, клиент давал полосу прокрутки и обрезал кнопки справа. С питомцем страница выше
		// на один ряд, а ряды уже на 40 px, чтобы полосе прокрутки, если клиент её всё же даст, хватало запаса.
		final boolean summon = player.hasSummon();
		final String suffix = pet ? " pet" : "";
		final int width = summon ? 480 : 520;
		final StringBuilder sb = new StringBuilder(12288);
		sb.append("<table width=").append(width).append("><tr>");
		sb.append("<td align=center>").append(button(tr("Фуллбаф мне"), BUFF + " set auto", summon ? 140 : 150)).append("</td>");
		sb.append("<td align=center>").append(button(PhantomBufferSets.title(), BUFF + " schemes", summon ? 120 : 130)).append("</td>");
		sb.append("<td align=center>").append(button(tr("Хил"), BUFF + " heal " + category + suffix, summon ? 100 : 110)).append("</td>");
		sb.append("<td align=center>").append(button(tr("Снять бафы"), BUFF + " cancel " + category + suffix, summon ? 100 : 110)).append("</td>");
		sb.append("</tr></table><br><font color=\"B09878\">").append(tr("Фуллбаф по классу")).append("</font><br1><table width=").append(width).append("><tr>");
		for (String[] role : ROLES)
		{
			sb.append("<td align=center>").append(button(tr(role[1]), BUFF + " set " + role[0] + suffix, summon ? 78 : 84)).append("</td>");
		}
		sb.append("</tr>");
		if (summon)
		{
			sb.append("<tr><td align=center colspan=3>").append(button(pet ? tr("Себе") : "[" + tr("Себе") + "]", BUFF + " " + category, 120)).append("</td>");
			sb.append("<td align=center colspan=3>").append(button(pet ? "[" + tr("Питомцу") + "]" : tr("Питомцу"), BUFF + " " + category + " pet", 120)).append("</td></tr>");
		}
		sb.append("</table><br>");

		sb.append("<table width=").append(width).append("><tr>");
		int column = 0;
		for (String type : types)
		{
			if (type.endsWith("_GROUP"))
			{
				continue; // наборы — кнопками выше, это не вкладки
			}
			if ((column > 0) && ((column % 6) == 0))
			{
				sb.append("</tr><tr>");
			}
			sb.append("<td align=center>").append(button(type.equalsIgnoreCase(category) ? "[" + categoryName(type) + "]" : categoryName(type), BUFF + " " + type + suffix, 80)).append("</td>");
			column++;
		}
		sb.append("</tr></table><br>");

		sb.append("<font color=\"LEVEL\">").append(categoryName(category)).append(tr("</font> — нажми на иконку, чтобы наложить баф")).append(pet ? tr(" питомцу") : "").append("<br1>");
		sb.append(iconGrid(table, category, suffix));
		return sb.toString();
	}

	private static String iconGrid(SchemeBufferTable table, String category, String suffix)
	{
		final StringBuilder sb = new StringBuilder(6144);
		sb.append("<table cellspacing=4><tr>");
		int column = 0;
		for (int skillId : table.getSkillsIdsByType(category))
		{
			if ((column > 0) && ((column % ICONS_PER_ROW) == 0))
			{
				sb.append("</tr><tr>");
			}
			sb.append("<td width=32 height=32 background=\"").append(icon(skillId)).append("\"><button value=\" \" action=\"bypass ").append(BUFF).append(" one ").append(skillId).append(' ').append(category).append(suffix).append("\" width=32 height=32 back=\"L2UI_CT1.ItemWindow_DF_Frame_Down\" fore=\"L2UI_CT1.ItemWindow_DF_Frame\"></td>");
			column++;
		}
		return sb.append("</tr></table>").toString();
	}

	private static boolean apply(Player player, Creature target, BuffSkillHolder holder)
	{
		if (holder == null)
		{
			return false;
		}

		final Skill skill = SkillData.getInstance().getSkill(holder.getId(), holder.getLevel());
		if (skill == null)
		{
			return false;
		}

		skill.applyEffects(player, target);
		return true;
	}

	private static boolean pay(Player player, int price)
	{
		return (price <= 0) || player.reduceAdena(ItemProcessType.FEE, price, player, true);
	}

	/**
	 * Как у доски Mobius: в бою, на олимпиаде, в осаде, с PvP-флагом, мёртвым или с кармой — нельзя.
	 */
	static boolean canUse(Player player)
	{
		if (CommunityBoardConfig.COMMUNITYBOARD_KARMA_DISABLED && (player.getKarma() > 0))
		{
			player.sendMessage(tr("С кармой доской пользоваться нельзя."));
			return false;
		}
		return notBusy(player);
	}

	/**
	 * {@link #canUse} без кармы: снять её можно и с кармой ({@link L2HubKarma}).
	 */
	static boolean notBusy(Player player)
	{
		if (CommunityBoardConfig.COMMUNITYBOARD_COMBAT_DISABLED && (player.isCastingNow() || player.isInCombat() || player.isInDuel() || player.isInOlympiadMode() || player.isInsideZone(ZoneId.SIEGE) || player.isInsideZone(ZoneId.PVP) || (player.getPvpFlag() > 0) || player.isAlikeDead() || player.isOnEvent() || player.isInStoreMode()))
		{
			player.sendMessage(tr("Сейчас нельзя: ты в бою, мёртв или на событии."));
			return false;
		}

		if (CommunityBoardConfig.COMMUNITYBOARD_PEACE_ONLY && !player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage(tr("Доской можно пользоваться только в мирной зоне."));
			return false;
		}
		return true;
	}

	/**
	 * Как {@link #canUse}, но без боя: на арену переносит сам ивент, а запись коротка, поэтому записаться можно и на каче (docs/PHANTOMS.md, 4.96). Что нельзя мёртвому и на ивенте, решает {@link PhantomEventBoard}.
	 */
	private static boolean canOpen(Player player)
	{
		if (CommunityBoardConfig.COMMUNITYBOARD_KARMA_DISABLED && (player.getKarma() > 0))
		{
			player.sendMessage(tr("С кармой доской пользоваться нельзя."));
			return false;
		}

		if (CommunityBoardConfig.COMMUNITYBOARD_PEACE_ONLY && !player.isInsideZone(ZoneId.PEACE))
		{
			player.sendMessage(tr("Доской можно пользоваться только в мирной зоне."));
			return false;
		}
		return true;
	}

	private static String categoryName(String type)
	{
		switch (type.toLowerCase())
		{
			case "buffs":
			{
				return tr("Бафы");
			}
			case "dances":
			{
				return tr("Танцы");
			}
			case "songs":
			{
				return tr("Песни");
			}
			case "chants":
			{
				return tr("Чанты");
			}
			case "special":
			{
				return tr("Особые");
			}
			case "resist":
			{
				return tr("Резисты");
			}
			default:
			{
				return type;
			}
		}
	}

	private static String icon(int skillId)
	{
		return skillId < 1000 ? String.format("icon.skill%04d", skillId) : "icon.skill" + skillId;
	}

	// ---------- GM-шоп ----------

	/**
	 * _bbshubshop [страница] | ms &lt;мультиселл&gt; &lt;страница&gt; | sell
	 */
	private static String shop(Player player, String[] args)
	{
		if ((args.length > 1) && args[1].equalsIgnoreCase("sell"))
		{
			if (canUse(player) && PhantomLootSell.canUse(player))
			{
				ThreadPool.schedule(() ->
				{
					if (PhantomLootSell.canUse(player))
					{
						final BuyListHolder list = new BuyListHolder(PhantomLootSell.LIST_ID);
						player.sendPacket(new BuyList(list, player.getAdena(), 0));
						player.sendPacket(new ExBuySellList(player, false));
					}
				}, 100);
			}
			return page(player, PhantomLootSell.title(), PhantomLootSell.content(SHOP));
		}
		int pageId = 0;
		if ((args.length > 3) && args[1].equalsIgnoreCase("ms"))
		{
			pageId = parseInt(args[3]);
			if (canUse(player))
			{
				MultisellData.getInstance().separateAndSendFromBoard(parseInt(args[2]), player);
			}
		}
		else if (args.length > 1)
		{
			pageId = parseInt(args[1]);
		}

		final int npcId = CommunityBoardConfig.COMMUNITY_SHOP_NPC;
		String htm = HtmCache.getInstance().getHtm(player, "data/html/merchant/" + npcId + (pageId > 0 ? "-" + pageId : "") + ".htm");
		if (htm == null)
		{
			htm = HtmCache.getInstance().getHtm(player, "data/html/merchant/" + npcId + ".htm");
			pageId = 0;
		}
		if (htm == null)
		{
			return page(player, tr("GM-шоп"), tr("Нет страниц GM-шопа (NPC ") + npcId + ").");
		}

		final Matcher body = BODY.matcher(htm);
		String content = TITLE.matcher(body.find() ? body.group(1) : htm).replaceAll("");
		content = NPC_CHAT.matcher(content).replaceAll("bypass " + SHOP + " $1");
		content = NPC_MULTISELL.matcher(content).replaceAll("bypass " + SHOP + " ms $1 " + pageId);
		if (pageId > 0)
		{
			content = button(tr("В начало GM-шопа"), SHOP, 150) + "<br>" + content;
		}
		content = button(PhantomLootSell.label(), SHOP + " sell", 170) + "<br>" + content;
		if ((pageId == 0) && townOn(L2HubKits.KEY))
		{
			content = button(tr("Стартовые наборы"), L2HubKits.COMMAND, 170) + "<br>" + content;
		}
		if (pageId == 0)
		{
			content = button(tr("Поиск вещи"), L2HubFind.COMMAND, 170) + "<br>" + content;
		}
		return page(player, tr("GM-шоп"), content);
	}

	// ---------- Напарники ----------

	/**
	 * _bbshubbuddy [действие имя]
	 */
	private static String buddy(Player player, String[] args)
	{
		if (!PhantomsConfig.PHANTOMS_ENABLED)
		{
			return page(player, tr("Напарники"), tr("Напарники выключены (EnablePhantoms в Phantoms.ini)."));
		}

		if (args.length > 1)
		{
			final String error = PhantomUi.handle(player, args[1], args.length > 2 ? args[2] : null);
			if (error != null)
			{
				player.sendMessage(error);
			}
		}
		else
		{
			PhantomUi.reopen(player);
		}
		return page(player, tr("Напарники"), PhantomUi.render(player, "bypass " + BUDDY));
	}

	// ---------- Мир ----------

	/**
	 * _bbshubworld — что творится в мире: охотники на доске, остальное открывается окном рядом с ней.
	 * @param player кто открыл
	 * @return страница
	 */
	public static String world(Player player)
	{
		final StringBuilder sb = new StringBuilder(1024).append("<table width=500>");
		if (CommunityBoardConfig.COMMUNITYBOARD_ENABLE_RECENT)
		{
			worldRow(sb, L2HUB_ENGLISH ? "Played together" : "Недавно играли вместе", L2HubRecent.COMMAND,
				L2HUB_ENGLISH ? "Find a hunting companion or a trader." : "Найти напарника по охоте или торговца.");
		}
		if (CommunityBoardConfig.COMMUNITYBOARD_ENABLE_GAZETTE)
		{
			worldRow(sb, L2HUB_ENGLISH ? "Aden Herald" : "Вестник Адена", L2HubGazette.COMMAND,
				L2HUB_ENGLISH ? "Today's news, tavern gossip and back issues." : "Газета дня, слухи из таверны и архив выпусков.");
		}
		worldRow(sb, tr("Пешки"), HUNTERS, tr("Кто где качается и торгует, телепорт к ним."));
		worldRow(sb, tr("Поручения дня"), "voice .daily", tr("Задания на сегодня, прогресс, награды и место дня."));
		worldRow(sb, tr("Рейд пешек"), "voice .raid", tr("Кто кого собирается бить, где сбор, сколько до боя."));
		worldRow(sb, tr("Мир сейчас"), "voice .world", tr("Суперчемпионы, сезонные события и расписание ивентов."));
		worldRow(sb, tr("Рейд-боссы"), L2HubRaids.COMMAND, tr("Кто жив, кто мёртв, метка на карте."));
		worldRow(sb, tr("Поиск вещи"), L2HubFind.COMMAND, tr("Что почём в GM-шопе и кто продаёт в лавках."));
		if (player.getKarma() > 0)
		{
			worldRow(sb, tr("Снять карму"), L2HubKarma.COMMAND, tr("За адену, счётчик PK не меняется."));
		}
		if (L2HubSkillLevels.shown(player))
		{
			worldRow(sb, tr("Уровни навыков"), L2HubSkillLevels.COMMAND, tr("Вернуть ранее изученный уровень навыка."));
		}
		return page(player, tr("Мир"), sb.append("</table>").toString());
	}

	private static void worldRow(StringBuilder sb, String label, String action, String note)
	{
		sb.append("<tr><td width=170 align=center>").append(button(label, action, 160)).append("</td><td width=330><font color=\"B09878\">").append(note).append("</font></td></tr><tr><td height=8></td></tr>");
	}

	// ---------- Охотники ----------

	/**
	 * _bbshubhunters [near|all|store] [страница] | go &lt;имя&gt; [вкладка] [страница]
	 */
	private static String hunters(Player player, String[] args)
	{
		if (!PhantomsConfig.PHANTOMS_ENABLED)
		{
			return page(player, tr("Пешки"), tr("Фантомы выключены (EnablePhantoms в Phantoms.ini)."));
		}

		int i = 1;
		if ((args.length > 2) && args[1].equalsIgnoreCase("go"))
		{
			if (canUse(player))
			{
				final String error = PhantomHunterUi.teleport(player, args[2]);
				if (error == null)
				{
					return null; // улетел — доска закрыта
				}
				player.sendMessage(error);
			}
			i = 3;
		}
		return page(player, tr("Пешки"), PhantomHunterUi.board(player, args.length > i ? args[i] : null, args.length > (i + 1) ? parseInt(args[i + 1]) : 0, "bypass " + HUNTERS));
	}

	// ---------- Клан ----------

	/**
	 * Вкладки раздела «Клан»: открытая — надписью, другая — кнопкой.
	 * @param current {@link #CLAN_RECRUIT} или {@link #CLAN_WARS}
	 * @return строка вкладок
	 */
	public static String clanTabs(String current)
	{
		return "<table width=420><tr><td width=210 align=center>" + clanTab(tr("Создание и набор"), CLAN_RECRUIT, current) + "</td><td width=210 align=center>" + clanTab(PhantomClanBoard.warsTitle(), CLAN_WARS, current) + "</td></tr></table><br>";
	}

	private static String clanTab(String label, String command, String current)
	{
		return command.equals(current) ? "<font color=\"LEVEL\">" + label + "</font>" : button(label, command, 170);
	}

	/**
	 * _bbshubclan [create &lt;имя&gt;] | действия набора ({@link PhantomClanBoard}). Бесклановому сверху форма создания клана: те же проверки, что у гранд-мастера (VillageMaster, create_clan), всё остальное решает {@link ClanTable#createClan}.
	 * @param player кто открыл
	 * @param args команда доски
	 * @return содержимое страницы
	 */
	public static String clan(Player player, String[] args)
	{
		if (!canUse(player))
		{
			return PhantomClanBoard.busy();
		}

		String[] rest = args;
		if ((args.length > 1) && args[1].equalsIgnoreCase("create"))
		{
			if (args.length < 3)
			{
				player.sendPacket(SystemMessageId.PLEASE_CREATE_YOUR_CLAN_NAME);
			}
			else if ((args.length > 3) || !ServerConfig.CLAN_NAME_TEMPLATE_PATTERN.matcher(args[2]).matches())
			{
				player.sendPacket(SystemMessageId.CLAN_NAME_IS_INVALID);
			}
			else
			{
				ClanTable.getInstance().createClan(player, args[2]);
			}
			rest = new String[]
			{
				args[0]
			};
		}

		final String content = PhantomClanBoard.getInstance().recruit(player, rest);
		return player.getClan() != null ? content : clanForm() + content;
	}

	private static String clanForm()
	{
		return "<table width=520><tr><td align=center><font color=\"LEVEL\">" + tr("Создать клан") + "</font><br1><font color=\"808080\">" + tr("С 10-го уровня. Имя: от 2 до 16 букв и цифр, без пробелов.") + "</font></td></tr>" //
			+ "<tr><td align=center><edit var=\"clan_name\" width=180 height=20></td></tr>" //
			+ "<tr><td align=center>" + button(tr("Создать клан"), CLAN_RECRUIT + " create $clan_name", 145) + "</td></tr></table><br>";
	}

	// ---------- Споты ----------

	/**
	 * _bbshubspots [от [страница]] | go &lt;номер&gt; &lt;от&gt; &lt;страница&gt; — без аргументов страница «Телепорт»: города и полосы уровней; дальше телепорт к спотам охотников (data/L2HubHuntSpots.xml) по уровню мобов.
	 * @param player кто открыл
	 * @param args команда доски
	 * @return страница или null, если улетел: доска закрыта
	 */
	public static String spots(Player player, String[] args)
	{
		if ((args.length > 4) && args[1].equalsIgnoreCase("go"))
		{
			if (spotTeleport(player, parseInt(args[2])))
			{
				return null;
			}
			return page(player, tr("Споты"), spotList(parseInt(args[3]), parseInt(args[4])));
		}
		return args.length > 1 ? page(player, tr("Споты"), spotList(parseInt(args[1]), args.length > 2 ? parseInt(args[2]) : 0)) : teleportPage(player);
	}

	private static String teleportPage(Player player)
	{
		final String html = HtmCache.getInstance().getHtm(player, TELEPORT_PATH);
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		return html == null ? page(player, tr("Телепорт"), spotBands()) : html.replace("%navigation%", navigation != null ? navigation : "").replace("%spot_bands%", spotBands());
	}

	private static String spotBands()
	{
		final StringBuilder sb = new StringBuilder(2048);
		sb.append("<table align=center border=\"0\"><tr>");
		for (int i = 0; i < SPOT_BANDS.length; i++)
		{
			if ((i > 0) && ((i % 3) == 0))
			{
				sb.append("</tr><tr>");
			}
			sb.append("<td align=center>").append(button(spotBand(SPOT_BANDS[i]) + " (" + spotsOf(SPOT_BANDS[i]).size() + ")", SPOTS + " " + SPOT_BANDS[i], 140)).append("</td>");
		}
		return sb.append("</tr></table>").toString();
	}

	private static String spotBand(int from)
	{
		final int to = spotBandEnd(from);
		return to == Integer.MAX_VALUE ? from + "+" : from + "-" + to;
	}

	private static int spotBandEnd(int from)
	{
		for (int band : SPOT_BANDS)
		{
			if (band > from)
			{
				return band;
			}
		}
		return Integer.MAX_VALUE;
	}

	/**
	 * Споты полосы уровней, номера в {@link HuntSpotData#getSpots}: одно имя и один разброс уровней — одна строка, самая людная по мобам (в файле таких групп спавна сотни).
	 */
	private static List<Integer> spotsOf(int from)
	{
		final List<HuntSpotData.HuntSpot> all = HuntSpotData.getInstance().getSpots();
		final int to = spotBandEnd(from);
		final Map<String, Integer> best = new HashMap<>();
		for (int i = 0; i < all.size(); i++)
		{
			final HuntSpotData.HuntSpot spot = all.get(i);
			if ((spot.level >= from) && (spot.level < to))
			{
				final String key = spot.name + "|" + spot.min + "|" + spot.max;
				final Integer old = best.get(key);
				if ((old == null) || (spot.mobs > all.get(old).mobs))
				{
					best.put(key, i);
				}
			}
		}
		final List<Integer> list = new ArrayList<>(best.values());
		list.sort(Comparator.<Integer> comparingInt(i -> all.get(i).level).thenComparing(i -> all.get(i).name).thenComparingInt(i -> i));
		return list;
	}

	private static String spotList(int from, int pageNo)
	{
		final List<HuntSpotData.HuntSpot> all = HuntSpotData.getInstance().getSpots();
		final List<Integer> list = spotsOf(from);
		final int pages = Math.max(1, (list.size() + SPOT_PAGE - 1) / SPOT_PAGE);
		final int current = Math.max(0, Math.min(pageNo, pages - 1));
		final StringBuilder sb = new StringBuilder(4096);
		sb.append(button(tr("К телепорту"), SPOTS, 110)).append("<br><font color=\"LEVEL\">").append(tr("Мобы ")).append(spotBand(from)).append("</font><br>");
		if (list.isEmpty())
		{
			return sb.append("<font color=\"808080\">").append(tr("На этих уровнях мест нет.")).append("</font>").toString();
		}

		sb.append("<table width=520><tr><td width=320><font color=\"LEVEL\">").append(tr("Место")).append("</font></td><td width=60><font color=\"LEVEL\">").append(tr("Ур.")).append("</font></td><td width=50><font color=\"LEVEL\">").append(tr("Мобов")).append("</font></td><td width=90></td></tr></table>");
		sb.append("<img src=\"L2UI.SquareGray\" width=520 height=1>");
		for (int index : list.subList(current * SPOT_PAGE, Math.min(list.size(), (current + 1) * SPOT_PAGE)))
		{
			final HuntSpotData.HuntSpot spot = all.get(index);
			sb.append("<table width=520><tr><td width=320>").append(spotName(spot.name)).append("</td><td width=60>").append(spot.min).append('-').append(spot.max).append("</td><td width=50>").append(spot.mobs).append("</td><td width=90>");
			sb.append(button(tr("Телепорт"), SPOTS + " go " + index + " " + from + " " + current, 80)).append("</td></tr></table>");
		}
		sb.append("<img src=\"L2UI.SquareGray\" width=520 height=1><br>");
		if (pages > 1)
		{
			sb.append("<table width=300><tr><td width=100>").append(current > 0 ? button(tr("Назад"), SPOTS + " " + from + " " + (current - 1), 60) : "").append("</td>");
			sb.append("<td width=100 align=center>").append(current + 1).append(" / ").append(pages).append("</td>");
			sb.append("<td width=100 align=right>").append((current + 1) < pages ? button(tr("Дальше"), SPOTS + " " + from + " " + (current + 1), 60) : "").append("</td></tr></table><br>");
		}
		if (CommunityBoardConfig.COMMUNITYBOARD_TELEPORT_PRICE > 0)
		{
			sb.append("<font color=\"808080\">").append(tr("Цена телепорта: ")).append(CommunityBoardConfig.COMMUNITYBOARD_TELEPORT_PRICE).append("</font>");
		}
		return sb.toString();
	}

	private static String spotName(String name)
	{
		String result = name;
		if (L2HUB_ENGLISH)
		{
			for (String[] side : COMPASS_EN)
			{
				result = result.replace(side[0], side[1]);
			}
		}
		return result;
	}

	/**
	 * Цена и запреты как у телепорта доски (_bbsteleport в HomeBoard, config/Custom/CommunityBoard.ini); как и окно охотников, из тюрьмы и инстанса не выпускает.
	 */
	private static boolean spotTeleport(Player player, int index)
	{
		final List<HuntSpotData.HuntSpot> all = HuntSpotData.getInstance().getSpots();
		if ((index < 0) || (index >= all.size()) || !canUse(player))
		{
			return false;
		}
		if (!CommunityBoardConfig.COMMUNITYBOARD_ENABLE_TELEPORTS)
		{
			player.sendMessage(tr("Телепорт доски выключен в настройках сервера (CommunityBoard.ini, CommunityEnableTeleports)."));
			return false;
		}
		if (player.isJailed() || (player.getInstanceId() != 0))
		{
			player.sendMessage(tr("Отсюда телепорт не работает."));
			return false;
		}
		final int price = CommunityBoardConfig.COMMUNITYBOARD_TELEPORT_PRICE;
		if (player.getInventory().getInventoryItemCount(CommunityBoardConfig.COMMUNITYBOARD_CURRENCY, -1) < price)
		{
			player.sendMessage(tr("Не хватает денег на телепорт."));
			return false;
		}

		player.disableAllSkills();
		player.sendPacket(new ShowBoard());
		if (price > 0)
		{
			player.destroyItemByItemId(ItemProcessType.FEE, CommunityBoardConfig.COMMUNITYBOARD_CURRENCY, price, player, true);
		}
		player.setIn7sDungeon(false);
		player.teleToLocation(all.get(index).entry, 0);
		ThreadPool.schedule(player::enableAllSkills, 3000);
		return true;
	}

	// ---------- Общее ----------

	/**
	 * Страница доски в общем оформлении: навигация слева, справа заголовок и содержимое.
	 */
	private static String page(Player player, String title, String content)
	{
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		return "<html><body><table width=700><tr><td height=10></td></tr></table><table width=20><tr><td valign=top>" + (navigation != null ? navigation : "") + "</td><td valign=top><center>" //
			+ "<table border=0 cellpadding=0 cellspacing=0 width=555 background=\"L2UI_CT1.Windows_DF_TooltipBG\">" //
			+ "<tr><td height=15></td></tr><tr><td align=center><font name=\"hs12\" color=\"CDB67F\">" + title + "</font></td></tr>" //
			+ "<tr><td><center><img src=\"L2UI.SquareGray\" width=200 height=1></center></td></tr><tr><td height=10></td></tr>" //
			+ "<tr><td align=center>" + content + "</td></tr><tr><td height=15></td></tr></table>" //
			+ "</center></td></tr></table></body></html>";
	}

	static String button(String label, String action, int width)
	{
		return "<button value=\"" + label + "\" action=\"bypass " + action + "\" width=" + width + " height=25 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">";
	}

	private static int parseInt(String value)
	{
		try
		{
			return Integer.parseInt(value);
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}
}
