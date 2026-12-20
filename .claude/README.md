# Skills de Claude de este proyecto

| Skill | Para qué | Origen | Licencia |
|---|---|---|---|
| `skills/mermaid` | Escribir y validar los diagramas Mermaid de `docs/*.md` | https://github.com/WH-2099/mermaid-skill | MIT |
| `skills/archify` | Generar los diagramas interactivos de `docs/diagramas/` | https://github.com/tt-a1i/archify | Apache-2.0 / MIT |
| `skills/security-audit` | Auditoría de seguridad guiada por `THREAT-MODEL.md` | https://github.com/cloudflare/security-audit-skill | ver su LICENSE |

Claude Code carga automáticamente las skills de `.claude/skills/` cuando abres esta carpeta.
La carpeta `skills/` está en `.gitignore` (pesa ~30 MB); para reinstalarlas en otro equipo:

```bash
git clone --depth 1 https://github.com/WH-2099/mermaid-skill.git /tmp/mermaid-skill
git clone --depth 1 https://github.com/tt-a1i/archify.git /tmp/archify
git clone --depth 1 https://github.com/cloudflare/security-audit-skill.git /tmp/security-audit-skill
cp -r /tmp/mermaid-skill/skills/mermaid .claude/skills/mermaid
cp -r /tmp/archify/archify .claude/skills/archify
cp -r /tmp/security-audit-skill/skills/security-audit .claude/skills/security-audit
```

## Comandos útiles (desde la raíz del repo, con Node 20+)

```bash
# Validar todos los diagramas Mermaid de la documentación
node .claude/skills/mermaid/scripts/mermaid-tool.mjs validate docs

# Regenerar un diagrama interactivo después de editar su JSON
node .claude/skills/archify/bin/archify.mjs finalize sequence docs/diagramas/fuentes/saga-compra.json docs/diagramas/saga-compra.html --quality showcase

# Plan de la auditoría completa de seguridad (no ejecuta nada, solo lee el repo)
node .claude/skills/security-audit/advise.cjs --repo .
```
