package blockchain.body;

/**
 * BodyHasLine — типы блоков, которые входят в проверяемую логическую линию.
 *
 * Общая семантика:
 *   prevLineBlockGlobalNumber — GLOBAL blockNumber предыдущего блока этой линии;
 *   prevLineBlockHash32       — hash32 предыдущего блока этой линии;
 *   lineSeq                   — порядковый номер шага линии.
 *
 * lineCode — логический идентификатор линии:
 *   - 0 для фиксированных системных линий (TECH, CONNECTION, USER_PROFILE)
 *     и для дефолтного канала, корнем которого является HEADER #0;
 *   - для пользовательского канала: GLOBAL blockNumber его CREATE_CHANNEL root.
 *
 * Важно: lineCode не обязан физически присутствовать в body. Для фиксированных
 * USER_PROFILE и CONNECTION он выводится из msg_type и метод lineCode() возвращает 0.
 * Для TEXT-каналов и TECH-блоков lineCode хранится в body явно.
 *
 * Полная проверка хвоста линии, prev hash и lineSeq выполняется сервером при AddBlock.
 */
public interface BodyHasLine {

    /** CORE не подписывает ordinal; до проверки канонического хвоста значение отсутствует. */
    int UNRESOLVED_SEQUENCE = -1;

    int lineCode();

    int prevLineBlockGlobalNumber();

    byte[] prevLineBlockHash32();

    int lineSeq();
}
