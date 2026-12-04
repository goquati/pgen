package playground.teavm;

import org.teavm.model.BasicBlock;
import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassHolderTransformerContext;
import org.teavm.model.FieldReference;
import org.teavm.model.Instruction;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.model.Variable;
import org.teavm.model.instructions.ExitInstruction;
import org.teavm.model.instructions.GetFieldInstruction;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.model.instructions.StringConstantInstruction;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

/**
 * Fixes two differences between TeaVM and the JVM that the generator runs into:
 * <ul>
 * <li>{@code KClass.qualifiedName} returns Kotlin's names again, see {@link KotlinNames}.</li>
 * <li>TeaVM's regex engine doesn't know the {@code \p{gc=Lu}} form of Unicode categories that KotlinPoet uses for
 * identifiers; the string constants are rewritten to the equivalent {@code \p{Lu}}.</li>
 * </ul>
 */
public class KotlinNamesPlugin implements TeaVMPlugin {
    private static final String CLASS_REFERENCE = "kotlin.jvm.internal.ClassReference";

    @Override
    public void install(TeaVMHost host) {
        host.add(new Transformer());
    }

    private static final class Transformer implements ClassHolderTransformer {
        @Override
        public void transformClass(ClassHolder cls, ClassHolderTransformerContext context) {
            if (cls.getName().startsWith("com.squareup.kotlinpoet.")) {
                rewriteGeneralCategories(cls);
            }
            if (!cls.getName().equals(CLASS_REFERENCE)) {
                return;
            }
            for (MethodHolder method : cls.getMethods()) {
                if (method.getName().equals("getQualifiedName") && method.parameterCount() == 0) {
                    method.setProgram(qualifiedNameProgram());
                }
            }
        }

        private void rewriteGeneralCategories(ClassHolder cls) {
            for (MethodHolder method : cls.getMethods()) {
                Program program = method.getProgram();
                if (program == null) {
                    continue;
                }
                for (BasicBlock block : program.getBasicBlocks()) {
                    for (Instruction instruction : block) {
                        if (instruction instanceof StringConstantInstruction constant
                                && constant.getConstant().contains("\\p{gc=")) {
                            constant.setConstant(constant.getConstant().replace("\\p{gc=", "\\p{"));
                        }
                    }
                }
            }
        }

        // return KotlinNames.qualifiedName(this.jClass)
        private Program qualifiedNameProgram() {
            Program program = new Program();
            Variable self = program.createVariable();
            BasicBlock block = program.createBasicBlock();

            Variable jClass = program.createVariable();
            GetFieldInstruction getField = new GetFieldInstruction();
            getField.setInstance(self);
            getField.setField(new FieldReference(CLASS_REFERENCE, "jClass"));
            getField.setFieldType(ValueType.object("java.lang.Class"));
            getField.setReceiver(jClass);
            block.add(getField);

            Variable result = program.createVariable();
            InvokeInstruction invoke = new InvokeInstruction();
            invoke.setType(InvocationType.SPECIAL);
            invoke.setMethod(new MethodReference(KotlinNames.class, "qualifiedName", Class.class, String.class));
            invoke.setArguments(jClass);
            invoke.setReceiver(result);
            block.add(invoke);

            ExitInstruction exit = new ExitInstruction();
            exit.setValueToReturn(result);
            block.add(exit);
            return program;
        }
    }
}
