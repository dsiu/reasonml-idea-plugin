package com.reason.lang.rescript;

import com.intellij.lexer.*;
import com.intellij.psi.tree.*;
import com.reason.lang.core.type.*;

import java.util.*;

import static com.intellij.psi.TokenType.*;

@SuppressWarnings("ALL")
%%

%{
    public ResFlexLexer(ORLangTypes types) {
        this.types = types;
    }

    private ORLangTypes types;
    private int tokenStartIndex;
    private CharSequence quotedStringId;
    private int commentDepth;
    private boolean inCommentString = false;
    private int commentReturnState = INITIAL;
    private boolean inRegexCharClass = false;
    private int[] templateBraceStack = new int[8];
    private int templateDepth = 0;

    //Store the start index of a token
    private void tokenStart() {
        tokenStartIndex = zzStartRead;
    }

    //Set the start index of the token to the stored index
    private void tokenEnd() {
        zzStartRead = tokenStartIndex;
    }

    private void pushTemplateInterpolation() {
        if (templateDepth == templateBraceStack.length) {
            templateBraceStack = Arrays.copyOf(templateBraceStack, templateBraceStack.length * 2);
        }
        templateBraceStack[templateDepth++] = 1;
    }
%}

%public
%class ResFlexLexer
%implements FlexLexer
%unicode
%function advance
%type IElementType

EOL=\n|\r|\r\n
WHITE_SPACE_CHAR=[\ \t\f]
WHITE_SPACE={WHITE_SPACE_CHAR}+

LOWERCASE=[a-z_]
UPPERCASE=[A-Z]
IDENTCHAR=[A-Za-z_0-9']

DECIMAL=[0-9]
DECIMAL_SEP=[0-9_]
HEXA=[0-9A-Fa-f]
HEXA_SEP=[0-9A-Fa-f_]
OCTAL=[0-7]
OCTAL_SEP=[0-7_]

DECIMAL_LITERAL={DECIMAL} {DECIMAL_SEP}*
HEXA_LITERAL="0" [xX] {HEXA} {HEXA_SEP}*
OCT_LITERAL="0" [oO] {OCTAL} {OCTAL_SEP}*
BIN_LITERAL="0" [bB] [0-1] [0-1_]*
INT_LITERAL= {DECIMAL_LITERAL} | {HEXA_LITERAL} | {OCT_LITERAL} | {BIN_LITERAL}
FLOAT_LITERAL={DECIMAL} {DECIMAL_SEP}* ("." {DECIMAL_SEP}* )? ([eE] [+-]? {DECIMAL} {DECIMAL_SEP}* )?
HEXA_FLOAT_LITERAL="0" [xX] {HEXA} {HEXA_SEP}* ("." {HEXA_SEP}* )? ([pP] [+-]? {DECIMAL} {DECIMAL_SEP}* )?
LITERAL_MODIFIER=[G-Zg-z]

LIDENT={LOWERCASE}{IDENTCHAR}*

ESCAPE_BACKSLASH="\\\\"
ESCAPE_SINGLE_QUOTE="\\'"
ESCAPE_LF="\\n"
ESCAPE_TAB="\\t"
ESCAPE_BACKSPACE="\\b"
ESCAPE_CR="\\r"
ESCAPE_QUOTE="\\\""
ESCAPE_DECIMAL="\\" {DECIMAL} {DECIMAL} {DECIMAL}
ESCAPE_HEXA="\\x" {HEXA} {HEXA}
ESCAPE_OCTAL="\\o" [0-3] {OCTAL} {OCTAL}
ESCAPE_CHAR= {ESCAPE_BACKSLASH} | {ESCAPE_SINGLE_QUOTE} | {ESCAPE_LF} | {ESCAPE_TAB} | {ESCAPE_BACKSPACE } | { ESCAPE_CR } | { ESCAPE_QUOTE } | {ESCAPE_DECIMAL} | {ESCAPE_HEXA} | {ESCAPE_OCTAL}

%state INITIAL
%state INITIAL_DIV
%state IN_LOWER_DECLARATION
%state IN_TEMPLATE
%state IN_TEMPLATE_EXPR_START
%state IN_STRING
%state IN_REGEX
%state IN_REGEX_FLAGS
%state IN_ML_COMMENT
%state IN_SL_COMMENT

%%

<YYINITIAL>  {
      [^]   { templateDepth = 0; inRegexCharClass = false; inCommentString = false; yybegin(INITIAL); yypushback(1); }
}

<INITIAL, INITIAL_DIV> {
    {WHITE_SPACE} { return WHITE_SPACE; }
    {EOL}         { return types.EOL; }

    "async"       { yybegin(INITIAL); return types.ASYNC; }
    "await"       { yybegin(INITIAL); return types.AWAIT; }
    "and"         { yybegin(INITIAL); return types.AND; }
    "as"          { yybegin(INITIAL); return types.AS; }
    "assert"      { yybegin(INITIAL); return types.ASSERT; }
    "catch"       { yybegin(INITIAL); return types.CATCH; }
    "constraint"  { yybegin(INITIAL); return types.CONSTRAINT; }
    "downto"      { yybegin(INITIAL); return types.DOWNTO; }
    "else"        { yybegin(INITIAL); return types.ELSE; }
    "exception"   { yybegin(INITIAL); return types.EXCEPTION; }
    "external"    { yybegin(IN_LOWER_DECLARATION); return types.EXTERNAL; }
    "for"         { yybegin(INITIAL); return types.FOR; }
    "if"          { yybegin(INITIAL); return types.IF; }
    "include"     { yybegin(INITIAL); return types.INCLUDE; }
    "inherit"     { yybegin(INITIAL); return types.INHERIT; }
    "initializer" { yybegin(INITIAL); return types.INITIALIZER; }
    "lazy"        { yybegin(INITIAL); return types.LAZY; }
    "let"         { yybegin(IN_LOWER_DECLARATION); return types.LET; }
    "list"        { yybegin(INITIAL_DIV); return types.LIST; }
    "dict" / "{"  { yybegin(INITIAL_DIV); return types.DICT; }
    "module"      { yybegin(INITIAL); return types.MODULE; }
    "mutable"     { yybegin(INITIAL); return types.MUTABLE; }
    "new"         { yybegin(INITIAL); return types.NEW; }
    "nonrec"      { yybegin(INITIAL); return types.NONREC; }
    "open"        { yybegin(INITIAL); return types.OPEN; }
    "pub"         { yybegin(INITIAL); return types.PUB; }
    "pri"         { yybegin(INITIAL); return types.PRI; }
    "raw"         { yybegin(INITIAL_DIV); return types.RAW; }
    "rec"         { yybegin(INITIAL); return types.REC; }
    "switch"      { yybegin(INITIAL); return types.SWITCH; }
    "try"         { yybegin(INITIAL); return types.TRY; }
    "type"        { yybegin(INITIAL); return types.TYPE; }
    "unpack"      { yybegin(INITIAL); return types.UNPACK; }
    "virtual"     { yybegin(INITIAL); return types.VIRTUAL; }
    "when"        { yybegin(INITIAL); return types.WHEN; }
    "while"       { yybegin(INITIAL); return types.WHILE; }
    "with"        { yybegin(INITIAL); return types.WITH; }

    "unit"        { yybegin(INITIAL_DIV); return types.UNIT; }
    "raise"       { yybegin(INITIAL); return types.RAISE; }
    "private"     { yybegin(INITIAL); return types.PRIVATE; }

    "None"        { yybegin(INITIAL_DIV); return types.NONE; }
    "Some"        { yybegin(INITIAL_DIV); return types.SOME; }

    "false"       { yybegin(INITIAL_DIV); return types.BOOL_VALUE; }
    "true"        { yybegin(INITIAL_DIV); return types.BOOL_VALUE; }

    "_"           { yybegin(INITIAL_DIV); return types.UNDERSCORE; }

    "'" ( {ESCAPE_CHAR} | . ) "'"    { yybegin(INITIAL_DIV); return types.CHAR_VALUE; }
    {LIDENT}                         { yybegin(INITIAL_DIV); return types.LIDENT; }
    {UPPERCASE}{IDENTCHAR}*          { yybegin(INITIAL_DIV); return types.UIDENT; }
    {INT_LITERAL}{LITERAL_MODIFIER}? { yybegin(INITIAL_DIV); return types.INT_VALUE; }
    ({FLOAT_LITERAL} | {HEXA_FLOAT_LITERAL}){LITERAL_MODIFIER}? { yybegin(INITIAL_DIV); return types.FLOAT_VALUE; }
    "'"{LOWERCASE}{IDENTCHAR}*       { yybegin(INITIAL_DIV); return types.TYPE_ARGUMENT; }
    "#"{UPPERCASE}{IDENTCHAR}*       { yybegin(INITIAL_DIV); return types.POLY_VARIANT; }
    "#"{LOWERCASE}{IDENTCHAR}*       { yybegin(INITIAL_DIV); return types.POLY_VARIANT; }
    "#"{INT_LITERAL}                 { yybegin(INITIAL_DIV); return types.POLY_VARIANT; }
    "#\"" ( "\\" [^\r\n] | [^\"\\\r\n] )* "\"" { yybegin(INITIAL_DIV); return types.POLY_VARIANT; }

    "`"  { yybegin(IN_TEMPLATE); return types.JS_STRING_OPEN; }
    "\"" { yybegin(IN_STRING); tokenStart(); }
    "/*" { commentReturnState = yystate(); yybegin(IN_ML_COMMENT); commentDepth = 1; inCommentString = false; tokenStart(); }
    "//" { commentReturnState = yystate(); yybegin(IN_SL_COMMENT); tokenStart(); }

    "++"  { yybegin(INITIAL); return types.STRING_CONCAT; }
    "##"  { yybegin(INITIAL); return types.SHARPSHARP; }
    "::"  { yybegin(INITIAL); return types.SHORTCUT; }
    "=>"  { yybegin(INITIAL); return types.ARROW; }
    "->"  { yybegin(INITIAL); return types.RIGHT_ARROW; }
    "<-"  { yybegin(INITIAL); return types.LEFT_ARROW; }
    "|>"  { yybegin(INITIAL); return types.PIPE_FORWARD; }
    "</"  { yybegin(INITIAL); return types.TAG_LT_SLASH; }
    "/>"  { yybegin(INITIAL_DIV); return types.TAG_AUTO_CLOSE; }

    "===" { yybegin(INITIAL); return types.EQEQEQ; }
    "=="  { yybegin(INITIAL); return types.EQEQ; }
    "="   { yybegin(INITIAL); return types.EQ; }
    "!==" { yybegin(INITIAL); return types.NOT_EQEQ; }
    "!="  { yybegin(INITIAL); return types.NOT_EQ; }
    ":="  { yybegin(INITIAL); return types.COLON_EQ; }
    ":>"  { yybegin(INITIAL); return types.COLON_GT; }
    "<="  { yybegin(INITIAL); return types.LT_OR_EQUAL; }
    //">="  { return types.GT_OR_EQUAL; } // Incompatible with type argument -> external x : (~props: Js.t<{..}>=?)
    "~~~" { yybegin(INITIAL); return types.BITWISE_NOT; }
    "|||" { yybegin(INITIAL); return types.BITWISE_OR; }
    "&&&" { yybegin(INITIAL); return types.BITWISE_AND; }
    "^^^" { yybegin(INITIAL); return types.BITWISE_XOR; }
    "<<"  { yybegin(INITIAL); return types.BITWISE_LSL; }
    ">>>" { yybegin(INITIAL); return types.BITWISE_LSR; }
    ">>"  { yybegin(INITIAL); return types.BITWISE_ASR; }
    "**"  { yybegin(INITIAL); return types.STAR_STAR; }
    "&&"  { yybegin(INITIAL); return types.L_AND; }
    "||"  { yybegin(INITIAL); return types.L_OR; }

    ","   { yybegin(INITIAL); return types.COMMA; }
    ":"   { yybegin(INITIAL); return types.COLON; }
    ";"   { yybegin(INITIAL); return types.SEMI; }
    "'"   { yybegin(INITIAL); return types.SINGLE_QUOTE; }
    "..." { yybegin(INITIAL); return types.DOTDOTDOT; }
    ".."  { yybegin(INITIAL); return types.DOTDOT; }
    "."   { yybegin(INITIAL); return types.DOT; }
    "|"   { yybegin(INITIAL); return types.PIPE; }
    "("   { yybegin(INITIAL); return types.LPAREN; }
    ")"   { yybegin(INITIAL_DIV); return types.RPAREN; }
    "{"   { if (templateDepth > 0) { templateBraceStack[templateDepth - 1]++; } yybegin(INITIAL); return types.LBRACE; }
    "}"   {
              if (templateDepth > 0) {
                  templateBraceStack[templateDepth - 1]--;
                  if (templateBraceStack[templateDepth - 1] == 0) {
                      templateDepth--;
                      yybegin(IN_TEMPLATE);
                      return types.RBRACE;
                  }
              }
              yybegin(INITIAL_DIV);
              return types.RBRACE;
          }
    "["   { yybegin(INITIAL); return types.LBRACKET; }
    "]"   { yybegin(INITIAL_DIV); return types.RBRACKET; }
    "@"   { yybegin(INITIAL); return types.ARROBASE; }
    "#"   { yybegin(INITIAL); return types.SHARP; }
    "?"   { yybegin(INITIAL); return types.QUESTION_MARK; }
    "!"   { yybegin(INITIAL); return types.EXCLAMATION_MARK; }
    "~"   { yybegin(INITIAL); return types.TILDE; }
    "&"   { yybegin(INITIAL); return types.AMPERSAND; }
    "$"   { yybegin(INITIAL); return types.DOLLAR; }

    "<"   { yybegin(INITIAL); return types.LT; }
    ">"   { yybegin(INITIAL); return types.GT; }

    "\^"  { yybegin(INITIAL); return types.CARRET; }
    "+."  { yybegin(INITIAL); return types.PLUSDOT; }
    "-."  { yybegin(INITIAL); return types.MINUSDOT; }
    "/."  { yybegin(INITIAL); return types.SLASHDOT; }
    "*."  { yybegin(INITIAL); return types.STARDOT; }
    "+"   { yybegin(INITIAL); return types.PLUS; }
    "-"   { yybegin(INITIAL); return types.MINUS; }
    "*"   { yybegin(INITIAL); return types.STAR; }
    "%"   { yybegin(INITIAL); return types.PERCENT; }
    "\\"  { yybegin(INITIAL); return types.BACKSLASH; }
}

<INITIAL> {
    "/"   { yybegin(IN_REGEX); inRegexCharClass = false; tokenStart(); }
}

<INITIAL_DIV> {
    "/"   { yybegin(INITIAL); return types.SLASH; }
}

<IN_LOWER_DECLARATION> {
  "rec"         { return types.REC; }
  "\\"          { return types.BACKSLASH; }
  "_"           { return types.UNDERSCORE; }
  "dict" / "{"  { yybegin(INITIAL_DIV); return types.DICT; }
  {LIDENT}      { yybegin(INITIAL_DIV); return types.LIDENT; }
  {WHITE_SPACE} { return WHITE_SPACE; }
  {EOL}         { return types.EOL; }
  <<EOF>>       { yybegin(INITIAL); }
  .             { yybegin(INITIAL); yypushback(1); tokenEnd();}
}

<IN_TEMPLATE> {
    "${"                                     { yypushback(1); yybegin(IN_TEMPLATE_EXPR_START); return types.DOLLAR; }
    "`"                                      { yybegin(INITIAL_DIV); return types.JS_STRING_CLOSE; }
    ( [^`\\$] | "\\" [^] | "$" [^{`\\$] )+   { return types.STRING_VALUE; }
    "$"                                      { return types.STRING_VALUE; }
    "\\"                                     { return types.STRING_VALUE; }
    <<EOF>>                                  { yybegin(INITIAL); }
}

<IN_TEMPLATE_EXPR_START> {
    "{"                                      { pushTemplateInterpolation(); yybegin(INITIAL); return types.LBRACE; }
}

<IN_STRING> {
    "\"" { yybegin(INITIAL_DIV); tokenEnd(); return types.STRING_VALUE; }
    "\\" {EOL} ([ \t] *) { }
    "\\" [\\\'\"ntbr ] { }
    "\\" [0-9] [0-9] [0-9] { }
    "\\" "o" [0-3] [0-7] [0-7] { }
    "\\" "x" [0-9a-fA-F] [0-9a-fA-F] { }
    "\\" . { }
    {EOL}  { }
    . { }
    <<EOF>> { yybegin(INITIAL_DIV); tokenEnd(); return types.STRING_VALUE; }
}

<IN_REGEX> {
    "\\" [^\r\n] { }
    "["          { inRegexCharClass = true; }
    "]"          { inRegexCharClass = false; }
    "/"          { if (!inRegexCharClass) { yybegin(IN_REGEX_FLAGS); } }
    {EOL}        { yybegin(INITIAL); yypushback(yylength()); tokenEnd(); return types.REGEX_VALUE; }
    .            { }
    <<EOF>>      { yybegin(INITIAL_DIV); tokenEnd(); return types.REGEX_VALUE; }
}

<IN_REGEX_FLAGS> {
    [a-zA-Z]+    { yybegin(INITIAL_DIV); tokenEnd(); return types.REGEX_VALUE; }
    [^]          { yybegin(INITIAL_DIV); yypushback(1); tokenEnd(); return types.REGEX_VALUE; }
    <<EOF>>      { yybegin(INITIAL_DIV); tokenEnd(); return types.REGEX_VALUE; }
}

<IN_ML_COMMENT> {
    "/*" { if (!inCommentString) { commentDepth += 1; } }
    "*/" { if (!inCommentString) { commentDepth -= 1; if(commentDepth == 0) { yybegin(commentReturnState); tokenEnd(); return types.MULTI_COMMENT; } } }
    "\"" { inCommentString = !inCommentString; }
    . | {EOL} { }
    <<EOF>> { yybegin(commentReturnState); tokenEnd(); return types.MULTI_COMMENT; }
}

<IN_SL_COMMENT> {
    .         { }
    {EOL}     { yybegin(commentReturnState); tokenEnd(); return types.SINGLE_COMMENT; }
    <<EOF>>   { yybegin(commentReturnState); tokenEnd(); return types.SINGLE_COMMENT; }
}

[^] { return BAD_CHARACTER; }
