import { Tag } from "antd";
import { demoSkills } from "../../mocks/future";
import { DemoNotice } from "../../components/Common";
import { titleCase } from "../../lib/presentation";
export function DemoSkillsPanel() {
  return (
    <section className="panel">
      <div className="section-heading">
        <h2>Skills, in perspective</h2>
        <Tag color="purple">PREVIEW</Tag>
      </div>
      <DemoNotice>
        Sample skill evidence only. These counts are not calculated from your
        account; a count means distinct accepted problems, not mastery.
      </DemoNotice>
      <div className="skill-tier-grid">
        {demoSkills.map((group) => (
          <div className="skill-tier" key={group.tier}>
            <h3>{titleCase(group.tier)}</h3>
            <div className="skill-chip-list">
              {group.skills.map((skill) => (
                <div className="skill-count" key={skill.id}>
                  <span>{skill.label}</span>
                  <strong>× {skill.solvedUnique}</strong>
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}
