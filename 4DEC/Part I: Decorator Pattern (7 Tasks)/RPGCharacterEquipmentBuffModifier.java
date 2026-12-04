import java.util.Objects;

// Component
interface Combatant {
    int getAttackPower();
    int getDefenseRating();
}

// Concrete Component
class BaseWarrior implements Combatant {

    @Override
    public int getAttackPower() {
        return 20;
    }

    @Override
    public int getDefenseRating() {
        return 10;
    }
}

// Base Decorator
abstract class CombatantDecorator implements Combatant {
    protected final Combatant combatant;

    public CombatantDecorator(Combatant combatant) {
        this.combatant = Objects.requireNonNull(combatant);
    }

    public Combatant getWrappedCombatant() {
        return combatant;
    }
}

// Permanent Equipment Decorators
class SteelArmorDecorator extends CombatantDecorator {

    public SteelArmorDecorator(Combatant combatant) {
        super(combatant);
    }

    @Override
    public int getAttackPower() {
        return combatant.getAttackPower();
    }

    @Override
    public int getDefenseRating() {
        return combatant.getDefenseRating() + 10;
    }
}

class FlamingSwordDecorator extends CombatantDecorator {

    public FlamingSwordDecorator(Combatant combatant) {
        super(combatant);
    }

    @Override
    public int getAttackPower() {
        return combatant.getAttackPower() + 15;
    }

    @Override
    public int getDefenseRating() {
        return combatant.getDefenseRating();
    }
}

// Temporary Spell Decorator
class TemporaryShieldSpell extends CombatantDecorator {

    public TemporaryShieldSpell(Combatant combatant) {
        super(combatant);
    }

    @Override
    public int getAttackPower() {
        return combatant.getAttackPower();
    }

    @Override
    public int getDefenseRating() {
        return combatant.getDefenseRating() + 25;
    }

    // Remove temporary spell without affecting permanent equipment
    public Combatant unwrap() {
        return getWrappedCombatant();
    }
}

// Client
public class RPGCharacterEquipmentBuffModifier {

    public static void printStats(String title, Combatant combatant) {
        System.out.println("\n" + title);
        System.out.println("Attack Power: " + combatant.getAttackPower());
        System.out.println("Defense Rating: " + combatant.getDefenseRating());
    }

    public static void verifyStats(
            Combatant combatant,
            int expectedAttack,
            int expectedDefense) {

        if (combatant.getAttackPower() != expectedAttack ||
            combatant.getDefenseRating() != expectedDefense) {

            throw new IllegalStateException("Combat stats verification failed!");
        }
    }

    public static void main(String[] args) {

        BaseWarrior warrior = new BaseWarrior();

        // Apply permanent equipment
        Combatant permanentGear = new FlamingSwordDecorator(
            new SteelArmorDecorator(warrior)
        );

        // Apply temporary shield spell
        TemporaryShieldSpell buffedWarrior =
            new TemporaryShieldSpell(permanentGear);

        System.out.println("=== RPG Equipment & Buff System ===");

        printStats("Base Warrior:", warrior);
        printStats("Permanent Equipment:", permanentGear);
        printStats("With Temporary Shield:", buffedWarrior);

        // Verify permanent equipment and temporary buff
        verifyStats(warrior, 20, 10);
        verifyStats(permanentGear, 35, 20);
        verifyStats(buffedWarrior, 35, 45);

        // Remove temporary spell
        Combatant warriorAfterDispel = buffedWarrior.unwrap();

        printStats("After Removing Temporary Shield:", warriorAfterDispel);

        // Verify permanent equipment remains intact
        verifyStats(warriorAfterDispel, 35, 20);

        // Verify the original equipment object was preserved
        if (warriorAfterDispel != permanentGear) {
            throw new IllegalStateException(
                "Permanent equipment was unexpectedly modified!"
            );
        }

        System.out.println("\nAll combat stats verified!");
        System.out.println("Temporary spell removed successfully!");
        System.out.println("Permanent equipment remains unchanged!");
    }
}
