package javax.naming.directory;

public interface DirContext {
    Attributes getAttributes(String name, String[] attrIds);
}
