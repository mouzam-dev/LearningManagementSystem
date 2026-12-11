using System;
using Microsoft.EntityFrameworkCore.Migrations;
using Npgsql.EntityFrameworkCore.PostgreSQL.Metadata;

#nullable disable

namespace LMS.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class QuranWithTajweed : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "QaidaLessons",
                columns: table => new
                {
                    Id = table.Column<int>(type: "integer", nullable: false)
                        .Annotation("Npgsql:ValueGenerationStrategy", NpgsqlValueGenerationStrategy.IdentityByDefaultColumn),
                    Number = table.Column<int>(type: "integer", nullable: false),
                    Title = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    TitleUr = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: true),
                    StartPage = table.Column<int>(type: "integer", nullable: false),
                    EndPage = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_QaidaLessons", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "TajweedFiles",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    OwnerId = table.Column<Guid>(type: "uuid", nullable: false),
                    ContentType = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: false),
                    SizeBytes = table.Column<int>(type: "integer", nullable: false),
                    Data = table.Column<byte[]>(type: "bytea", nullable: false),
                    CreatedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_TajweedFiles", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "TajweedHomework",
                columns: table => new
                {
                    Id = table.Column<int>(type: "integer", nullable: false)
                        .Annotation("Npgsql:ValueGenerationStrategy", NpgsqlValueGenerationStrategy.IdentityByDefaultColumn),
                    TeacherId = table.Column<Guid>(type: "uuid", nullable: false),
                    Title = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    Instructions = table.Column<string>(type: "character varying(2000)", maxLength: 2000, nullable: true),
                    Track = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    QaidaLessonNumber = table.Column<int>(type: "integer", nullable: true),
                    PageFrom = table.Column<int>(type: "integer", nullable: true),
                    PageTo = table.Column<int>(type: "integer", nullable: true),
                    SurahNumber = table.Column<int>(type: "integer", nullable: true),
                    AyahFrom = table.Column<int>(type: "integer", nullable: true),
                    AyahTo = table.Column<int>(type: "integer", nullable: true),
                    AudioFileId = table.Column<Guid>(type: "uuid", nullable: true),
                    DueDate = table.Column<DateOnly>(type: "date", nullable: false),
                    CreatedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_TajweedHomework", x => x.Id);
                    table.ForeignKey(
                        name: "FK_TajweedHomework_Users_TeacherId",
                        column: x => x.TeacherId,
                        principalTable: "Users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "TajweedPositions",
                columns: table => new
                {
                    UserId = table.Column<Guid>(type: "uuid", nullable: false),
                    Track = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    QaidaLessonNumber = table.Column<int>(type: "integer", nullable: false),
                    QaidaPage = table.Column<int>(type: "integer", nullable: false),
                    SurahNumber = table.Column<int>(type: "integer", nullable: false),
                    AyahNumber = table.Column<int>(type: "integer", nullable: false),
                    UpdatedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: false),
                    UpdatedById = table.Column<Guid>(type: "uuid", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_TajweedPositions", x => x.UserId);
                    table.ForeignKey(
                        name: "FK_TajweedPositions_Users_UserId",
                        column: x => x.UserId,
                        principalTable: "Users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "QaidaBooks",
                columns: table => new
                {
                    Id = table.Column<int>(type: "integer", nullable: false),
                    Title = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    SourceNote = table.Column<string>(type: "character varying(1000)", maxLength: 1000, nullable: false),
                    FileId = table.Column<Guid>(type: "uuid", nullable: true),
                    PageCount = table.Column<int>(type: "integer", nullable: false),
                    UpdatedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_QaidaBooks", x => x.Id);
                    table.ForeignKey(
                        name: "FK_QaidaBooks_TajweedFiles_FileId",
                        column: x => x.FileId,
                        principalTable: "TajweedFiles",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.SetNull);
                });

            migrationBuilder.CreateTable(
                name: "TajweedAssignments",
                columns: table => new
                {
                    Id = table.Column<int>(type: "integer", nullable: false)
                        .Annotation("Npgsql:ValueGenerationStrategy", NpgsqlValueGenerationStrategy.IdentityByDefaultColumn),
                    HomeworkId = table.Column<int>(type: "integer", nullable: false),
                    StudentId = table.Column<Guid>(type: "uuid", nullable: false),
                    Status = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    PracticeCount = table.Column<int>(type: "integer", nullable: false),
                    PractisedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: true),
                    StudentAudioFileId = table.Column<Guid>(type: "uuid", nullable: true),
                    SubmittedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: true),
                    Feedback = table.Column<string>(type: "character varying(2000)", maxLength: 2000, nullable: true),
                    Rating = table.Column<int>(type: "integer", nullable: true),
                    FeedbackAudioFileId = table.Column<Guid>(type: "uuid", nullable: true),
                    ReviewedAt = table.Column<DateTime>(type: "timestamp without time zone", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_TajweedAssignments", x => x.Id);
                    table.CheckConstraint("CK_TajweedAssignments_Rating_Range", "\"Rating\" IS NULL OR \"Rating\" BETWEEN 1 AND 3");
                    table.ForeignKey(
                        name: "FK_TajweedAssignments_TajweedHomework_HomeworkId",
                        column: x => x.HomeworkId,
                        principalTable: "TajweedHomework",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                    table.ForeignKey(
                        name: "FK_TajweedAssignments_Users_StudentId",
                        column: x => x.StudentId,
                        principalTable: "Users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateIndex(
                name: "IX_QaidaBooks_FileId",
                table: "QaidaBooks",
                column: "FileId");

            migrationBuilder.CreateIndex(
                name: "IX_QaidaLessons_Number",
                table: "QaidaLessons",
                column: "Number",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_TajweedAssignments_HomeworkId_StudentId",
                table: "TajweedAssignments",
                columns: new[] { "HomeworkId", "StudentId" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_TajweedAssignments_StudentId_Status",
                table: "TajweedAssignments",
                columns: new[] { "StudentId", "Status" });

            migrationBuilder.CreateIndex(
                name: "IX_TajweedFiles_OwnerId",
                table: "TajweedFiles",
                column: "OwnerId");

            migrationBuilder.CreateIndex(
                name: "IX_TajweedHomework_TeacherId_CreatedAt",
                table: "TajweedHomework",
                columns: new[] { "TeacherId", "CreatedAt" });
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "QaidaBooks");

            migrationBuilder.DropTable(
                name: "QaidaLessons");

            migrationBuilder.DropTable(
                name: "TajweedAssignments");

            migrationBuilder.DropTable(
                name: "TajweedPositions");

            migrationBuilder.DropTable(
                name: "TajweedFiles");

            migrationBuilder.DropTable(
                name: "TajweedHomework");
        }
    }
}
